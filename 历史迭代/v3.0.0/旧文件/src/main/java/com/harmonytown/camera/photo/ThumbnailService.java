package com.harmonytown.camera.photo;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;

public final class ThumbnailService {
    private final PhotoLibrary library;
    private final Path cacheDir;

    public ThumbnailService(PhotoLibrary library) throws IOException {
        this.library = library;
        this.cacheDir = library.root().resolve(".thumbnails");
        Files.createDirectories(cacheDir);
    }

    public byte[] thumbnail(String id, int maxSide) throws IOException {
        int clamped = Math.max(64, Math.min(maxSide, 1024));
        Path source = library.fileOf(id);
        String key = Integer.toHexString(id.hashCode()) + "-"
                + Files.getLastModifiedTime(source).toMillis() + "-"
                + Files.size(source) + "-" + clamped + ".jpg";
        Path cache = cacheDir.resolve(key);

        if (Files.isRegularFile(cache)) {
            return Files.readAllBytes(cache);
        }

        BufferedImage sourceImage = ImageIO.read(source.toFile());
        if (sourceImage == null) {
            throw new IOException("Unsupported image: " + id);
        }
        int srcW = sourceImage.getWidth();
        int srcH = sourceImage.getHeight();
        double scale = Math.min(1.0, (double) clamped / Math.max(srcW, srcH));
        int dstW = Math.max(1, (int) Math.round(srcW * scale));
        int dstH = Math.max(1, (int) Math.round(srcH * scale));

        BufferedImage target = new BufferedImage(dstW, dstH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = target.createGraphics();
        try {
            g.setColor(Color.BLACK);
            g.fillRect(0, 0, dstW, dstH);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(sourceImage, 0, 0, dstW, dstH, null);
        } finally {
            g.dispose();
        }

        byte[] bytes = encodeJpeg(target, 0.86f);
        Files.write(cache, bytes);
        return bytes;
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
}
