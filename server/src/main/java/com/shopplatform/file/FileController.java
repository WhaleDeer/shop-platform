package com.shopplatform.file;

import com.shopplatform.common.ApiResponse;
import com.shopplatform.common.Audit;
import com.shopplatform.security.AuthContext;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequestMapping("/api")
public class FileController {

    private final FileService fileService;

    public FileController(FileService fileService) {
        this.fileService = fileService;
    }

    @PostMapping("/files")
    @Audit(module = "file", action = "upload")
    public ApiResponse<Map<String, Object>> upload(@RequestParam("file") MultipartFile file) {
        AuthContext.requireLogin();
        return ApiResponse.ok(fileService.upload(file));
    }
}
