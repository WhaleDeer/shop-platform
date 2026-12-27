package com.shopplatform.file;

import com.shopplatform.common.BizException;
import com.shopplatform.common.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class FileService {

    private static final long MAX_SIZE = 5L * 1024 * 1024;
    private static final Set<String> ALLOWED_EXT = Set.of("jpg", "jpeg", "png", "webp");

    private final Path uploadRoot;

    public FileService(@Value("${app.upload-dir}") String uploadDir) {
        this.uploadRoot = Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    public Map<String, Object> upload(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "文件不能为空");
        }
        if (file.getSize() > MAX_SIZE) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "文件大小不能超过 5MB");
        }
        String original = file.getOriginalFilename();
        String ext = extensionOf(original);
        if (ext == null || !ALLOWED_EXT.contains(ext)) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "仅支持 jpg/jpeg/png/webp 图片");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "文件读取失败");
        }
        String magic = detectMagic(bytes);
        String normalizedExt = "jpeg".equals(ext) ? "jpg" : ext;
        if (magic == null || !magic.equals(normalizedExt)) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "文件内容与扩展名不匹配");
        }
        String contentType = file.getContentType();
        if (contentType == null || !contentTypeMatches(magic, contentType)) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "Content-Type 不被允许");
        }
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        String subDir = String.format("%04d/%02d", today.getYear(), today.getMonthValue());
        String fileName = UUID.randomUUID().toString().replace("-", "") + "." + normalizedExt;
        try {
            Path dir = uploadRoot.resolve(subDir).normalize();
            if (!dir.startsWith(uploadRoot)) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "非法路径");
            }
            Files.createDirectories(dir);
            Files.write(dir.resolve(fileName), bytes);
        } catch (IOException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "文件保存失败");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("url", "/uploads/" + subDir + "/" + fileName);
        return result;
    }

    private static String extensionOf(String name) {
        if (name == null || name.lastIndexOf('.') < 0) {
            return null;
        }
        return name.substring(name.lastIndexOf('.') + 1).toLowerCase();
    }

    private static String detectMagic(byte[] b) {
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G'
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) {
            return "png";
        }
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "webp";
        }
        return null;
    }

    private static boolean contentTypeMatches(String magic, String contentType) {
        String ct = contentType.toLowerCase();
        return switch (magic) {
            case "jpg" -> ct.equals("image/jpeg") || ct.equals("image/jpg");
            case "png" -> ct.equals("image/png");
            case "webp" -> ct.equals("image/webp");
            default -> false;
        };
    }
}
