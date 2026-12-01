package com.daze.media;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ImageUrlsTest {

    private static final String CLOUD = "daze-test";

    @Test
    void localPathsAreAllowed() {
        assertThat(ImageUrls.allowed("/images/banner-1.jpg", "")).isTrue();
        assertThat(ImageUrls.allowed("/images/banner-1.jpg", CLOUD)).isTrue();
    }

    @Test
    void protocolRelativeAndScriptUrlsAreRefused() {
        assertThat(ImageUrls.allowed("//evil.example/x.jpg", CLOUD)).isFalse();
        assertThat(ImageUrls.allowed("javascript:alert(1)", CLOUD)).isFalse();
        assertThat(ImageUrls.allowed("data:image/png;base64,AAAA", CLOUD)).isFalse();
        assertThat(ImageUrls.allowed("http://example.com/a.jpg", CLOUD)).isFalse();
        assertThat(ImageUrls.allowed("/a b.jpg", CLOUD)).isFalse();
        assertThat(ImageUrls.allowed("/../secret", CLOUD)).isFalse();
        assertThat(ImageUrls.allowed("", CLOUD)).isFalse();
        assertThat(ImageUrls.allowed(null, CLOUD)).isFalse();
    }

    @Test
    void otherCloudsAreRefusedAndOwnCloudIsAllowed() {
        assertThat(ImageUrls.allowed("https://res.cloudinary.com/someone-else/image/upload/v1/a.jpg", CLOUD)).isFalse();
        assertThat(ImageUrls.allowed("https://res.cloudinary.com/daze-test-2/image/upload/v1/a.jpg", CLOUD)).isFalse();
        assertThat(ImageUrls.allowed("https://res.cloudinary.com/daze-test/image/upload/v1/a.jpg", CLOUD)).isTrue();
        assertThat(ImageUrls.allowed("https://res.cloudinary.com/daze-test/image/upload/c_fill,w_800/v1/a.jpg", CLOUD)).isTrue();
        assertThat(ImageUrls.allowed("https://res.cloudinary.com/daze-test/image/upload/v1/a.jpg?x=<script>", CLOUD)).isFalse();
    }

    @Test
    void blankCloudRefusesCloudinary() {
        assertThat(ImageUrls.allowed("https://res.cloudinary.com/daze-test/image/upload/v1/a.jpg", "")).isFalse();
        assertThat(ImageUrls.allowed("https://res.cloudinary.com//image/upload/v1/a.jpg", "")).isFalse();
        assertThat(ImageUrls.allowed("https://res.cloudinary.com/daze-test/image/upload/v1/a.jpg", null)).isFalse();
    }

    @Test
    void acceptsOwnCloudVideosOnly() {
        assertThat(ImageUrls.allowed("https://res.cloudinary.com/daze-test/video/upload/q_auto/v1/a.mp4", CLOUD)).isTrue();
        assertThat(ImageUrls.allowed("https://res.cloudinary.com/daze-test/video/upload/so_0,f_jpg,q_auto/v1/a.jpg", CLOUD)).isTrue();
        assertThat(ImageUrls.allowed("https://res.cloudinary.com/someone-else/video/upload/v1/a.mp4", CLOUD)).isFalse();
        assertThat(ImageUrls.allowed("https://res.cloudinary.com/daze-test/raw/upload/v1/a.mp4", CLOUD)).isFalse();
    }
}
