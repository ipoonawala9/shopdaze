package com.daze.media;

import com.daze.common.UnauthorizedException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** End-to-end tests only (profile "e2e"): stands in for Cloudinary's upload endpoint so browser tests never leave the machine. */
@Profile("e2e")
@RestController
class E2eCloudinaryController {

    private final CloudinarySigner signer;

    E2eCloudinaryController(CloudinarySigner signer) {
        this.signer = signer;
    }

    @PostMapping("/api/test/cloudinary/upload")
    Map<String, Object> upload(@RequestParam("file") MultipartFile file, @RequestParam("api_key") String apiKey,
            @RequestParam("timestamp") String timestamp, @RequestParam("folder") String folder,
            @RequestParam("allowed_formats") String allowedFormats, @RequestParam("signature") String signature) {
        Map<String, String> signed = Map.of("allowed_formats", allowedFormats, "folder", folder, "timestamp", timestamp);
        if (!signer.matches(signed, signature)) {
            throw new UnauthorizedException("invalid signature");
        }
        String publicId = folder + "/e2e-" + UUID.randomUUID();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("public_id", publicId);
        out.put("version", 1);
        out.put("format", allowedFormats.contains("mp4") ? "mp4" : "png");
        out.put("signature", signer.sign(Map.of("public_id", publicId, "version", "1")));
        return out;
    }
}
