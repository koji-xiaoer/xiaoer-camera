#!/usr/bin/env node
"use strict";

/*
 * Read-only browser smoke test for the local PhotoWebServer pages.
 * Start `./gradlew webDev`, copy the two printed URLs into MANAGE_URL and
 * DISPLAY_URL, then run this script. It never submits login or upload forms.
 */

const manageUrl = process.env.MANAGE_URL;
const displayUrl = process.env.DISPLAY_URL;
if (!manageUrl || !displayUrl) {
  console.error("Usage: MANAGE_URL=... DISPLAY_URL=... node tools/web-ui-test.cjs");
  process.exit(2);
}

let chromium;
try {
  ({ chromium } = require(process.env.PLAYWRIGHT_CORE || "playwright-core"));
} catch (error) {
  console.error("playwright-core is required. Install it or set PLAYWRIGHT_CORE to its package directory.");
  console.error(error.message);
  process.exit(2);
}

function must(condition, message) {
  if (!condition) throw new Error(message);
}

async function waitForPhotos(page) {
  await page.waitForFunction(() => {
    const meta = document.querySelector("#pageMeta");
    const gallery = document.querySelector("#gallery");
    return meta && gallery && !meta.textContent.includes("正在读取") && !gallery.textContent.includes("正在读取");
  }, null, { timeout: 15000 });
}

async function main() {
  const errors = [];
  const browser = await chromium.launch({
    executablePath: process.env.CHROME_PATH || undefined,
    args: process.env.CHROME_NO_SANDBOX ? ["--no-sandbox"] : []
  });
  try {
    const page = await browser.newPage({ viewport: { width: 1280, height: 720 } });
    page.on("pageerror", (error) => errors.push(String(error)));
    page.on("console", (message) => {
      if (message.type() === "error") errors.push(message.text());
    });

    await page.goto(manageUrl, { waitUntil: "networkidle" });
    await waitForPhotos(page);
    const cards = await page.locator(".photo-card").count();
    must(cards > 0, "The management page needs at least one photo; run webDev with fixtures.");

    await page.locator("#viewToggle").click();
    await page.waitForFunction((count) => document.querySelectorAll(".row").length === count, cards);
    await page.locator("#viewToggle").click();
    await page.waitForFunction((count) => document.querySelectorAll(".photo-card").length === count, cards);

    await page.locator(".photo-card").first().click();
    await page.waitForSelector("#viewer:not([hidden])");
    const scene = await page.locator("#viewer .flip-scene").boundingBox();
    must(scene && scene.width === 1280 && scene.height === 720,
      `The fullscreen viewer did not fill the viewport: ${JSON.stringify(scene)}`);
    await page.locator("#viewerCaptionBtn").click();
    await page.waitForTimeout(900);
    must(await page.locator("#flipCard").evaluate((node) => node.classList.contains("flipped")),
      "The photo did not flip to the caption side.");
    await page.locator("#viewerClose").click();

    await page.locator('.nav-item[data-filter="pending"]').click();
    await page.waitForFunction(() => document.querySelector("#pageTitle").textContent === "未上传");
    await page.waitForTimeout(250);
    const pending = await page.locator(".photo-card").count();
    if (pending > 0) {
      await page.locator(".photo-card [data-check]").first().click();
      await page.locator('#selectionActions [data-action="upload"]').click();
      await page.waitForSelector("#uploadModal:not([hidden])");
      must(await page.locator("#uploadConfirm").isDisabled(),
        "Upload confirmation must be disabled before approval is checked.");
      await page.locator("#approveUpload").check();
      must(!(await page.locator("#uploadConfirm").isDisabled()),
        "Upload confirmation stayed disabled after approval was checked.");
      await page.locator("#uploadCancel").click();
      await page.locator('#selectionActions [data-action="clear"]').click();
    }

    const display = await browser.newPage({ viewport: { width: 1920, height: 1080 } });
    display.on("pageerror", (error) => errors.push(String(error)));
    await display.goto(displayUrl, { waitUntil: "networkidle" });
    await display.waitForFunction(() => document.querySelectorAll(".display-card").length > 0, null, { timeout: 15000 });
    must(await display.locator("#siteLoginBtn, #selectModeBtn, #primaryAction").count() === 0,
      "The display page exposed management controls.");
    await display.locator(".display-card").first().click();
    await display.waitForSelector("#displayViewer:not([hidden])");
    await display.locator("#displayCaptionBtn").click();
    await display.waitForTimeout(900);
    must(await display.locator("#displayFlipCard").evaluate((node) => node.classList.contains("flipped")),
      "The display page did not flip to its caption side.");
    await display.locator("#displayClose").click();

    must(errors.length === 0, `Browser errors:\n${errors.join("\n")}`);
    console.log(`UI smoke test passed: ${cards} photos, ${pending} pending, management + display pages.`);
  } finally {
    await browser.close();
  }
}

main().catch((error) => {
  console.error(error.stack || String(error));
  process.exit(1);
});
