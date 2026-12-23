package com.harmonytown.camera.web;

import com.harmonytown.camera.photo.PhotoLibrary;
import com.harmonytown.camera.photo.PhotoRecord;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Validates an already-approved batch and performs the site upload.
 * The batch size, approval flag and trash state are checked here again so a
 * forged request cannot bypass the UI.
 */
public final class UploadService {
    public static final int MAX_BATCH = 30;
    private static final long COMPRESS_THRESHOLD = 1_200_000L;
    private static final int MAX_IMAGE_SIDE = 1600;

    private final PhotoLibrary library;
    private final SiteClient site;

    public UploadService(PhotoLibrary library, SiteClient site) {
        this.library = library;
        this.site = site;
    }

    public UploadResult upload(List<String> ids, String note, boolean approved) throws IOException, SiteException {
        if (!approved) {
            throw new IllegalArgumentException("需要先审核并确认照片");
        }
        if (ids == null || ids.isEmpty()) {
            throw new IllegalArgumentException("没有选择照片");
        }
        if (ids.size() > MAX_BATCH) {
            throw new IllegalArgumentException("单次最多上传 " + MAX_BATCH + " 张");
        }

        List<PhotoRecord> records = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (String id : ids) {
            if (!PhotoLibrary.isValidId(id) || seen.contains(id)) {
                continue;
            }
            PhotoRecord record = library.find(id);
            if (record == null) {
                throw new IllegalArgumentException("照片不存在：" + id);
            }
            if (record.trashed) {
                throw new IllegalArgumentException("回收站里的照片不能上传：" + id);
            }
            if (record.uploaded) {
                throw new IllegalArgumentException("照片已经上传过：" + id);
            }
            seen.add(id);
            records.add(record);
        }
        if (records.isEmpty()) {
            throw new IllegalArgumentException("没有可上传的照片");
        }
        if (records.size() > MAX_BATCH) {
            throw new IllegalArgumentException("单次最多上传 " + MAX_BATCH + " 张");
        }

        SiteClient.SiteStatus status = site.status(true);
        if (!status.loggedIn()) {
            throw new SiteException(401, "LOGIN_REQUIRED",
                    status.message() == null || status.message().isBlank() ? "请先登录网站" : status.message());
        }

        List<String> siteFiles = new ArrayList<>();
        Map<String, String> captions = new LinkedHashMap<>();
        int uploaded = 0;
        try {
            for (PhotoRecord record : records) {
                Path file = library.fileOf(record.id);
                UploadPayload payload = preparePayload(file, record.id);
                String siteFile = site.uploadImage(payload.data(), payload.filename(), payload.contentType());
                siteFiles.add(siteFile);
                uploaded++;
                String caption = record.caption == null ? "" : record.caption.trim();
                if (!caption.isEmpty()) {
                    captions.put(siteFile, caption);
                }
            }
            site.publishPost(note, siteFiles, captions);
        } catch (SiteException e) {
            throw new SiteException(e.httpStatus(), e.siteStatus(),
                    uploaded > 0 ? "已上传 " + uploaded + " 张，但" + e.getMessage() : e.getMessage(), e);
        }

        long now = System.currentTimeMillis();
        for (int i = 0; i < records.size(); i++) {
            PhotoRecord record = records.get(i);
            String siteFile = siteFiles.get(i);
            library.update(record.id, r -> {
                r.uploaded = true;
                r.siteFile = siteFile;
                r.uploadedAt = now;
            });
        }
        return new UploadResult(uploaded, siteFiles);
    }

    private UploadPayload preparePayload(Path file, String localName) throws IOException {
        byte[] original = Files.readAllBytes(file);
        String lower = localName.toLowerCase(Locale.ROOT);
        String contentType = lower.endsWith(".png") ? "image/png"
                : (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) ? "image/jpeg"
                : "application/octet-stream";
        if (original.length <= COMPRESS_THRESHOLD) {
            return new UploadPayload(original, localName, contentType);
        }

        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(original));
            if (image == null) {
                return new UploadPayload(original, localName, contentType);
            }
            int srcW = image.getWidth();
            int srcH = image.getHeight();
            double scale = Math.min(1.0, (double) MAX_IMAGE_SIDE / Math.max(srcW, srcH));
            int dstW = Math.max(1, (int) Math.round(srcW * scale));
            int dstH = Math.max(1, (int) Math.round(srcH * scale));
            BufferedImage target = new BufferedImage(dstW, dstH, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = target.createGraphics();
            try {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                g.drawImage(image, 0, 0, dstW, dstH, null);
            } finally {
                g.dispose();
            }
            byte[] jpeg = encodeJpeg(target, 0.82f);
            if (jpeg.length >= original.length) {
                return new UploadPayload(original, localName, contentType);
            }
            String base = localName.contains(".") ? localName.substring(0, localName.lastIndexOf('.')) : localName;
            return new UploadPayload(jpeg, base + ".jpg", "image/jpeg");
        } catch (Exception e) {
            return new UploadPayload(original, localName, contentType);
        }
    }

    private static byte[] encodeJpeg(BufferedImage image, float quality) throws IOException {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpg");
        if (!writers.hasNext()) {
            throw new IOException("No JPEG writer");
        }
        ImageWriter writer = writers.next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(quality);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ImageOutputStream stream = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(stream);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    public record UploadResult(int uploaded, List<String> siteFiles) {
    }

    private record UploadPayload(byte[] data, String filename, String contentType) {
    }
}
