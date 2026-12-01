package com.daze.media;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class CloudinarySignerTest {

    private final CloudinarySigner signer = new CloudinarySigner(new CloudinaryProperties("demo", "key", "abcd", ""));

    @Test
    void matchesCloudinaryDocsExample() {
        String signature = signer.sign(Map.of("eager", "w_400,h_300,c_pad|w_260,h_200,c_crop", "public_id", "sample_image",
                "timestamp", "1315060510"));
        assertThat(signature).isEqualTo("bfd09f95f331f558cbd1320e67aa8d488770583e");
    }

    @Test
    void matchesIsExactAndCaseInsensitiveOnHex() {
        Map<String, String> params = Map.of("public_id", "a/b", "version", "3");
        String good = signer.sign(params);
        assertThat(signer.matches(params, good)).isTrue();
        assertThat(signer.matches(params, good.toUpperCase())).isTrue();
        assertThat(signer.matches(params, good.substring(1))).isFalse();
        assertThat(signer.matches(params, null)).isFalse();
        assertThat(signer.matches(Map.of("public_id", "a/b", "version", "4"), good)).isFalse();
    }

    @Test
    void uploadUrlDefaultsToCloudinaryAndToStringHidesSecret() {
        assertThat(new CloudinaryProperties("demo", "k", "s", "").uploadUrl()).isEqualTo("https://api.cloudinary.com/v1_1/demo/image/upload");
        assertThat(new CloudinaryProperties("demo", "k", "s", "/api/test/cloudinary/upload").uploadUrl()).isEqualTo("/api/test/cloudinary/upload");
        assertThat(new CloudinaryProperties("demo", "k", "topsecret", "").toString()).doesNotContain("topsecret");
        assertThat(new CloudinaryProperties("demo", "k", "", "").configured()).isFalse();
    }
}
