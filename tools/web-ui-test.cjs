#!/usr/bin/env node
"use strict";

/*
 * Browser smoke test for the local-only PhotoWebServer pages.
 * Start `./gradlew webDev`, copy the two printed URLs into MANAGE_URL and
 * DISPLAY_URL, then run this script. It reads and filters photos but never
 * changes the photo files or captions; right-click copy changes the clipboard.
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

async function waitForCardCount(page, count) {
  await page.waitForFunction((expected) => document.querySelectorAll(".photo-card").length === expected,
    count, { timeout: 5000 });
}

async function waitForOrder(page, ids) {
  await page.waitForFunction((expected) => {
    const actual = Array.from(document.querySelectorAll(".photo-card")).map((node) => node.dataset.id);
    return actual.join(",") === expected.join(",");
  }, ids, { timeout: 5000 });
}

async function main() {
  const errors = [];
  const remoteRequests = [];
  const browser = await chromium.launch({
    executablePath: process.env.CHROME_PATH || undefined,
    args: process.env.CHROME_NO_SANDBOX ? ["--no-sandbox"] : []
  });
  try {
    const localOrigins = new Set([new URL(manageUrl).origin, new URL(displayUrl).origin]);
    const context = await browser.newContext({
      viewport: { width: 1280, height: 720 },
      permissions: ["clipboard-read", "clipboard-write"]
    });
    const page = await context.newPage();
    page.on("pageerror", (error) => errors.push(String(error)));
    page.on("console", (message) => {
      if (message.type() === "error") errors.push(message.text());
    });
    page.on("request", (request) => {
      const url = new URL(request.url());
      if (!localOrigins.has(url.origin) || url.pathname.startsWith("/api/site/")) {
        remoteRequests.push(request.url());
      }
    });

    await page.goto(manageUrl, { waitUntil: "networkidle" });
    await waitForPhotos(page);
    const cards = await page.locator(".photo-card").count();
    must(cards === 4, `Expected 4 fixture photos, got ${cards}`);
    must((await page.title()).startsWith("更好的拍照截图管理"), "The management page title was not renamed.");
    must((await page.locator(".brand-name").textContent()).trim() === "更好的拍照截图管理",
      "The management page brand was not renamed.");
    must(!(await page.locator(".brand-sub").textContent()).includes("和谐小镇"),
      "The management page still carries specific-server branding.");
    must(await page.locator("#siteLoginBtn, #loginModal, #uploadModal, #siteStatusText").count() === 0,
      "Remote site login/upload controls are still present.");
    must(await page.locator('#selectionActions [data-action="upload"]').count() === 0,
      "An upload action is still present in the selection bar.");
    must(await page.locator("#primaryAction").isHidden(), "The upload/primary action should not be visible.");
    must((await page.locator("#countFavorite").textContent()).trim() === "2", "Favorite count should be 2.");
    must((await page.locator("#countTrash").textContent()).trim() === "0", "Trash count should be 0.");
    must((await page.locator("#pageMeta").textContent()).includes("共 4 张"), "Page meta should report four photos.");

    const dimensionOptions = await page.locator("#filterDimension option").allTextContents();
    must(dimensionOptions.includes("主世界") && dimensionOptions.includes("下界")
      && dimensionOptions.includes("末地") && dimensionOptions.includes("未记录"),
    `Unexpected dimension options: ${dimensionOptions.join(" | ")}`);
    const shaderOptions = await page.locator("#filterShader option").allTextContents();
    must(shaderOptions.includes("Test Shader") && shaderOptions.includes("无光影")
      && shaderOptions.includes("未记录"), `Unexpected shader options: ${shaderOptions.join(" | ")}`);
    must(await page.locator("#clearMetaFilters").isHidden(), "Clear filters should start hidden.");

    await page.locator("#filterDimension").selectOption("minecraft:overworld");
    await waitForCardCount(page, 1);
    must(await page.locator(".photo-card").getAttribute("data-id") === "2026-12-22_21-16-52.png",
      "Dimension filter selected the wrong photo.");
    must((await page.locator(".card-scene").textContent()).includes("主世界"), "Scene summary is missing dimension.");
    must(!(await page.locator("#pageMeta").textContent()).includes("共 4 张"), "Filtered count should not show the total only.");
    must(await page.locator("#clearMetaFilters").isVisible(), "Clear filters should appear when a filter is active.");

    await page.locator("#filterWeather").selectOption("clear");
    await page.locator("#filterShader").selectOption("Test Shader");
    await page.locator("#filterServer").selectOption("单人世界");
    await waitForCardCount(page, 1);
    must(await page.locator(".photo-card").getAttribute("data-id") === "2026-12-22_21-16-52.png",
      "Combined metadata filters selected the wrong photo.");

    await page.locator("#clearMetaFilters").click();
    await waitForCardCount(page, cards);
    await page.locator("#filterWeather").selectOption("thunder");
    await waitForCardCount(page, 1);
    must(await page.locator(".photo-card").getAttribute("data-id") === "2026-12-23_12-48-03.png",
      "Weather filter selected the wrong photo.");
    await page.locator("#filterShader").selectOption("__none__");
    await waitForCardCount(page, 1);
    must((await page.locator(".photo-card").getAttribute("data-id")) === "2026-12-23_12-48-03.png",
      "Shader filter should match the photo without a shader.");
    await page.locator("#clearMetaFilters").click();

    await page.locator("#filterDimension").selectOption("__missing__");
    await waitForCardCount(page, 1);
    must(await page.locator(".photo-card").getAttribute("data-id") === "2026-12-20_19-44-05.png",
      "Missing-metadata filter selected the wrong photo.");
    await page.locator("#clearMetaFilters").click();
    await waitForCardCount(page, cards);
    must(await page.locator("#clearMetaFilters").isHidden(), "Clear filters should hide after clearing.");

    const newestOrder = [
      "2026-12-23_13-02-11.png",
      "2026-12-23_12-48-03.png",
      "2026-12-22_21-16-52.png",
      "2026-12-20_19-44-05.png"
    ];
    const fovHighOrder = [
      "2026-12-23_13-02-11.png",
      "2026-12-22_21-16-52.png",
      "2026-12-23_12-48-03.png",
      "2026-12-20_19-44-05.png"
    ];
    const fovLowOrder = [
      "2026-12-23_12-48-03.png",
      "2026-12-22_21-16-52.png",
      "2026-12-23_13-02-11.png",
      "2026-12-20_19-44-05.png"
    ];
    await page.locator("#sortBy").selectOption("fovHigh");
    await waitForOrder(page, fovHighOrder);
    await page.locator("#sortBy").selectOption("fovLow");
    await waitForOrder(page, fovLowOrder);
    await page.locator("#sortBy").selectOption("newest");
    await waitForOrder(page, newestOrder);
    await page.locator("#sortBy").selectOption("dayNew");
    await waitForOrder(page, newestOrder);
    await page.locator("#sortBy").selectOption("dayOld");
    await waitForOrder(page, [
      "2026-12-22_21-16-52.png",
      "2026-12-23_12-48-03.png",
      "2026-12-23_13-02-11.png",
      "2026-12-20_19-44-05.png"
    ]);

    await page.locator("#viewToggle").click();
    await page.waitForFunction((count) => document.querySelectorAll(".row").length === count, cards);
    must(await page.locator(".row-scene").count() === 3, "The list should show scene summaries for three sidecars.");
    await page.locator("#viewToggle").click();
    await page.waitForFunction((count) => document.querySelectorAll(".photo-card").length === count, cards);

    await page.locator('.nav-item[data-filter="favorite"]').click();
    await waitForCardCount(page, 2);
    await page.locator('.nav-item[data-filter="all"]').click();
    await waitForCardCount(page, cards);

    await page.locator("#sortBy").selectOption("fovLow");
    await waitForOrder(page, fovLowOrder);
    const firstId = await page.locator(".photo-card").first().getAttribute("data-id");
    await page.locator(".photo-card").first().click();
    await page.waitForSelector("#viewer:not([hidden])");
    must(await page.locator("#viewerTitle").textContent() === firstId, "Viewer opened the wrong photo.");
    must((await page.locator("#viewerState").textContent()).includes("下界")
      && (await page.locator("#viewerState").textContent()).includes("40°"), "Viewer scene summary is missing.");
    must((await page.locator("#viewerMeta").textContent()).includes("960 × 540"),
      "Viewer file metadata is missing resolution.");

    await page.locator("#viewerCaptionBtn").click();
    await page.waitForTimeout(900);
    must(await page.locator("#flipCard").evaluate((node) => node.classList.contains("flipped")),
      "The photo did not flip to the caption side.");
    const backMeta = await page.locator("#backMeta").innerText();
    for (const label of ["维度", "天气", "游戏内时间", "视野", "视角", "玩家", "服务器", "光影包", "坐标", "分辨率"]) {
      must(backMeta.includes(label), `The photo back is missing metadata label: ${label}`);
    }
    for (const value of ["下界", "雷暴", "第 6174 天 18:00", "40°", "第三人称（背后）", "Tester", "Secret Server", "无光影"]) {
      must(backMeta.includes(value), `The photo back is missing metadata value: ${value}`);
    }
    must(await page.evaluate(() => document.activeElement === document.querySelector("#captionInput")),
      "The caption input did not receive focus after flipping.");
    await page.keyboard.press("ArrowRight");
    await page.waitForTimeout(150);
    must(await page.locator("#viewerTitle").textContent() === firstId,
      "Viewer navigation must not fire while the caption input is focused.");
    await page.locator("#viewerClose").click();

    await page.locator(".photo-card").first().click();
    await page.waitForSelector("#viewer:not([hidden])");
    const secondId = await page.locator(".photo-card").nth(1).getAttribute("data-id");
    const thirdId = await page.locator(".photo-card").nth(2).getAttribute("data-id");
    await page.keyboard.press("ArrowRight");
    await page.waitForFunction((id) => document.querySelector("#viewerTitle").textContent === id, secondId);
    await page.keyboard.press("a");
    await page.waitForFunction((id) => document.querySelector("#viewerTitle").textContent === id, firstId);
    await page.keyboard.press("d");
    await page.waitForFunction((id) => document.querySelector("#viewerTitle").textContent === id, secondId);
    await page.mouse.move(640, 360);
    await page.mouse.wheel(0, 100);
    await page.waitForFunction((id) => document.querySelector("#viewerTitle").textContent === id, thirdId);
    await page.waitForTimeout(260);
    await page.mouse.wheel(0, -100);
    await page.waitForFunction((id) => document.querySelector("#viewerTitle").textContent === id, secondId);

    await page.mouse.click(640, 360, { button: "right" });
    await page.waitForFunction(() => {
      const toast = document.querySelector("#toast");
      return toast && !toast.hidden && document.querySelector("#toastText").textContent.includes("复制");
    }, null, { timeout: 5000 });
    const clipboardTypes = await page.evaluate(async () => {
      try {
        const items = await navigator.clipboard.read();
        return items.flatMap((item) => item.types);
      } catch (error) {
        return [];
      }
    });
    must(clipboardTypes.includes("image/png"), "The clipboard did not contain image/png after right-click copy.");
    await page.locator("#viewerClose").click();

    await page.waitForFunction(() => document.querySelector("#toast").hidden, null, { timeout: 6000 });
    await page.locator(".photo-card").first().click({ button: "right" });
    await page.waitForFunction(() => {
      const toast = document.querySelector("#toast");
      return toast && !toast.hidden && document.querySelector("#toastText").textContent.includes("复制");
    }, null, { timeout: 5000 });
    must(await page.locator("#viewer").isHidden(), "Right-clicking a photo must not open the viewer.");
    must(await page.locator("#selectionBar").isHidden(), "Right-clicking a photo must not enter selection mode.");

    const display = await context.newPage();
    display.on("pageerror", (error) => errors.push(String(error)));
    display.on("console", (message) => {
      if (message.type() === "error") errors.push(message.text());
    });
    display.on("request", (request) => {
      const url = new URL(request.url());
      if (!localOrigins.has(url.origin) || url.pathname.startsWith("/api/site/")) {
        remoteRequests.push(request.url());
      }
    });
    await display.goto(displayUrl, { waitUntil: "networkidle" });
    await display.waitForFunction(() => document.querySelectorAll(".display-card").length > 0, null, { timeout: 15000 });
    must((await display.title()).startsWith("更好的拍照截图管理"), "The display page title was not renamed.");
    must((await display.locator(".display-head h1").textContent()).includes("更好的拍照截图管理"),
      "The display header was not renamed.");
    must(!(await display.locator(".display-head h1").textContent()).includes("和谐小镇"),
      "The display page still carries specific-server branding.");
    must(await display.locator("#siteLoginBtn, #selectModeBtn, #primaryAction").count() === 0,
      "The display page exposed management controls.");
    const displayText = await display.locator("body").innerText();
    must(!displayText.includes("Secret Server") && !displayText.includes("Tester")
      && !displayText.includes("Test Shader"), "The display page leaked local metadata.");
    await display.locator(".display-card").first().click();
    await display.waitForSelector("#displayViewer:not([hidden])");
    await display.locator("#displayCaptionBtn").click();
    await display.waitForTimeout(900);
    must(await display.locator("#displayFlipCard").evaluate((node) => node.classList.contains("flipped")),
      "The display page did not flip to its caption side.");
    await display.locator("#displayClose").click();

    must(remoteRequests.length === 0, `The management pages made remote requests:\n${remoteRequests.join("\n")}`);
    must(errors.length === 0, `Browser errors:\n${errors.join("\n")}`);
    console.log(`UI smoke test passed: 4 photos, metadata filters/sorts, viewer keys/wheel, clipboard copy, local-only pages.`);
  } finally {
    await browser.close();
  }
}

main().catch((error) => {
  console.error(error.stack || String(error));
  process.exit(1);
});
