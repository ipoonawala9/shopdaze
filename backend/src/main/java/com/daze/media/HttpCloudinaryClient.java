package com.daze.media;

import java.time.Clock;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

/** Signed {@code image/destroy} calls, made on a virtual thread so the request that triggered them never waits. */
@Component
class HttpCloudinaryClient implements CloudinaryClient {

    private static final Logger log = LoggerFactory.getLogger(HttpCloudinaryClient.class);

    private final CloudinaryProperties props;
    private final CloudinarySigner signer;
    private final Clock clock;
    private final RestClient client;

    HttpCloudinaryClient(CloudinaryProperties props, CloudinarySigner signer, Clock clock, RestClient.Builder builder) {
        this.props = props;
        this.signer = signer;
        this.clock = clock;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(8000);
        this.client = builder.clone().requestFactory(factory).build();
    }

    @Override
    public void destroy(String publicId) {
        destroy(publicId, "image");
    }

    @Override
    public void destroyVideo(String publicId) {
        destroy(publicId, "video");
    }

    private void destroy(String publicId, String resourceType) {
        String url = destroyUrl(resourceType);
        if (publicId == null || publicId.isBlank() || !props.configured() || url == null) {
            return;
        }
        Thread.startVirtualThread(() -> {
            try {
                long timestamp = clock.instant().getEpochSecond();
                MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
                form.add("public_id", publicId);
                form.add("timestamp", Long.toString(timestamp));
                form.add("api_key", props.apiKey());
                form.add("signature", signer.sign(Map.of("public_id", publicId, "timestamp", Long.toString(timestamp))));
                client.post().uri(url).contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form).retrieve().toBodilessEntity();
            } catch (RuntimeException e) {
                log.warn("could not delete a file from Cloudinary: {}", e.getClass().getSimpleName());
            }
        });
    }

    /** The destroy address next to the upload address; null when uploads go somewhere that isn't Cloudinary (e2e). */
    private String destroyUrl(String resourceType) {
        String upload = "video".equals(resourceType) ? props.videoUploadUrl() : props.uploadUrl();
        if (!upload.startsWith("https://") || !upload.endsWith("/upload")) {
            return null;
        }
        return upload.substring(0, upload.length() - "/upload".length()) + "/destroy";
    }
}
