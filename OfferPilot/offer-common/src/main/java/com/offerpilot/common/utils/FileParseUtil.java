package com.offerpilot.common.utils;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;

import java.io.InputStream;

public class FileParseUtil {

    /**
     * 提取 PDF 文本（带图片 OCR 兜底）
     */
    public static String extractTextFromPdf(InputStream inputStream) {
        try (PDDocument document = PDDocument.load(inputStream)) {
            PDFTextStripper stripper = new PDFTextStripper();
            String text = stripper.getText(document);
            
            if (text == null || text.trim().isEmpty()) {
                StringBuilder ocrText = new StringBuilder();
                for (org.apache.pdfbox.pdmodel.PDPage page : document.getPages()) {
                    org.apache.pdfbox.pdmodel.PDResources resources = page.getResources();
                    for (org.apache.pdfbox.cos.COSName name : resources.getXObjectNames()) {
                        if (resources.isImageXObject(name)) {
                            org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject image = 
                                (org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject) resources.getXObject(name);
                            java.io.File tempFile = java.io.File.createTempFile("ocr_", "." + image.getSuffix());
                            javax.imageio.ImageIO.write(image.getImage(), image.getSuffix() != null ? image.getSuffix() : "png", tempFile);
                            ocrText.append(extractTextFromImage(tempFile)).append("\n");
                            tempFile.delete();
                        }
                    }
                }
                if (ocrText.length() > 0) {
                    return ocrText.toString();
                }
            }
            return text;
        } catch (Exception e) {
            throw new RuntimeException("PDF 文件解析失败: " + e.getMessage(), e);
        }
    }

    /**
     * 提取 DOCX 文本（带图片 OCR 兜底）
     */
    public static String extractTextFromDocx(InputStream inputStream) {
        try (XWPFDocument document = new XWPFDocument(inputStream);
             XWPFWordExtractor extractor = new XWPFWordExtractor(document)) {
             
            String text = extractor.getText();
            if (text == null || text.trim().isEmpty()) {
                StringBuilder ocrText = new StringBuilder();
                for (org.apache.poi.xwpf.usermodel.XWPFPictureData pic : document.getAllPictures()) {
                    byte[] data = pic.getData();
                    java.io.File tempFile = java.io.File.createTempFile("ocr_", "." + pic.suggestFileExtension());
                    java.nio.file.Files.write(tempFile.toPath(), data);
                    ocrText.append(extractTextFromImage(tempFile)).append("\n");
                    tempFile.delete();
                }
                if (ocrText.length() > 0) {
                    return ocrText.toString();
                }
            }
            return text;
        } catch (Exception e) {
            throw new RuntimeException("DOCX 文件解析失败: " + e.getMessage(), e);
        }
    }

    /**
     * 提取 DOC 文本（带图片 OCR 兜底）
     */
    public static String extractTextFromDoc(InputStream inputStream) {
        try (org.apache.poi.hwpf.HWPFDocument document = new org.apache.poi.hwpf.HWPFDocument(inputStream);
             org.apache.poi.hwpf.extractor.WordExtractor extractor = new org.apache.poi.hwpf.extractor.WordExtractor(document)) {
             
            String text = extractor.getText();
            if (text == null || text.trim().isEmpty()) {
                StringBuilder ocrText = new StringBuilder();
                for (org.apache.poi.hwpf.usermodel.Picture pic : document.getPicturesTable().getAllPictures()) {
                    byte[] data = pic.getContent();
                    java.io.File tempFile = java.io.File.createTempFile("ocr_", "." + pic.suggestFileExtension());
                    java.nio.file.Files.write(tempFile.toPath(), data);
                    ocrText.append(extractTextFromImage(tempFile)).append("\n");
                    tempFile.delete();
                }
                if (ocrText.length() > 0) {
                    return ocrText.toString();
                }
            }
            return text;
        } catch (Exception e) {
            throw new RuntimeException("DOC 文件解析失败: " + e.getMessage(), e);
        }
    }

    /**
     * 提取图片文本 (OCR)
     */
    public static String extractTextFromImage(java.io.File imageFile) {
        try {
            net.sourceforge.tess4j.ITesseract instance = new net.sourceforge.tess4j.Tesseract();
            // 显式指定训练数据路径为项目根目录的 tessdata
            instance.setDatapath(new java.io.File("tessdata").getAbsolutePath());
            instance.setLanguage("chi_sim+eng");
            return instance.doOCR(imageFile);
        } catch (Exception e) {
            throw new RuntimeException("图片 OCR 识别失败，可能是缺少 tessdata 训练数据", e);
        }
    }

    /**
     * 从原简历文件 (PDF / DOCX / DOC) 中自动提取候选人证件照并编码为 Base64 Data URI。
     * 自动过滤尺寸过小的装饰性小图标，仅选取符合人像比例的照片。
     */
    public static String extractPortraitBase64(java.io.File file) {
        if (file == null || !file.exists() || !file.isFile()) return null;
        String name = file.getName().toLowerCase();
        try {
            java.awt.image.BufferedImage best = null;
            int bestArea = 0;

            if (name.endsWith(".pdf")) {
                try (PDDocument doc = PDDocument.load(file)) {
                    int pageLimit = Math.min(doc.getNumberOfPages(), 2);
                    for (int i = 0; i < pageLimit; i++) {
                        org.apache.pdfbox.pdmodel.PDResources res = doc.getPage(i).getResources();
                        if (res == null) continue;
                        for (org.apache.pdfbox.cos.COSName cosName : res.getXObjectNames()) {
                            if (res.isImageXObject(cosName)) {
                                org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject imgObj =
                                        (org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject) res.getXObject(cosName);
                                java.awt.image.BufferedImage img = imgObj.getImage();
                                if (isLikelyPortrait(img) && img.getWidth() * img.getHeight() > bestArea) {
                                    best = img;
                                    bestArea = img.getWidth() * img.getHeight();
                                }
                            }
                        }
                    }
                }
            } else if (name.endsWith(".docx")) {
                try (java.io.InputStream is = new java.io.FileInputStream(file);
                     XWPFDocument doc = new XWPFDocument(is)) {
                    for (org.apache.poi.xwpf.usermodel.XWPFPictureData pic : doc.getAllPictures()) {
                        java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(pic.getData()));
                        if (isLikelyPortrait(img) && img.getWidth() * img.getHeight() > bestArea) {
                            best = img;
                            bestArea = img.getWidth() * img.getHeight();
                        }
                    }
                }
            } else if (name.endsWith(".doc")) {
                try (java.io.InputStream is = new java.io.FileInputStream(file);
                     org.apache.poi.hwpf.HWPFDocument doc = new org.apache.poi.hwpf.HWPFDocument(is)) {
                    for (org.apache.poi.hwpf.usermodel.Picture pic : doc.getPicturesTable().getAllPictures()) {
                        java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(pic.getContent()));
                        if (isLikelyPortrait(img) && img.getWidth() * img.getHeight() > bestArea) {
                            best = img;
                            bestArea = img.getWidth() * img.getHeight();
                        }
                    }
                }
            }

            if (best == null) return null;
            // 若原图分辨率过大则等比缩放至宽度不超过 300px，兼顾打印清晰度与响应体积
            if (best.getWidth() > 300) {
                int targetW = 300;
                int targetH = Math.max(1, (int) Math.round((double) best.getHeight() * targetW / best.getWidth()));
                java.awt.image.BufferedImage scaled = new java.awt.image.BufferedImage(targetW, targetH, java.awt.image.BufferedImage.TYPE_INT_RGB);
                java.awt.Graphics2D g2 = scaled.createGraphics();
                g2.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g2.drawImage(best, 0, 0, targetW, targetH, java.awt.Color.WHITE, null);
                g2.dispose();
                best = scaled;
            }
            java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(best, "png", baos);
            return "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(baos.toByteArray());
        } catch (Exception ignored) {
            return null;
        }
    }

    private static boolean isLikelyPortrait(java.awt.image.BufferedImage img) {
        if (img == null) return false;
        int w = img.getWidth();
        int h = img.getHeight();
        if (w < 60 || h < 70) return false;
        double ratio = (double) w / h;
        // 标准一寸/二寸及常见简历证件照宽高比（排除细长横幅或整页扫描件）
        return ratio >= 0.50 && ratio <= 1.15 && !(w > 1000 && h > 1300);
    }
}
