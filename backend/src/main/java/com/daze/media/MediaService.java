package com.daze.media;

import com.daze.common.BadRequestException;
import com.daze.common.UnavailableException;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/** Signed direct-to-Cloudinary uploads: hands out tickets and checks what the browser says it uploaded. */
@Service
public class MediaService {

    public static final long MAX_BYTES = 10L * 1024 * 1024;
    public static final String PRODUCTS_FOLDER = "daze/products";
    public static final String SITE_FOLDER = "daze/site";
    static final List<String> FORMATS = List.of("jpg", "jpeg", "png", "webp", "heic");
    static final String UNVERIFIED = "that upload couldn't be verified — try again";
    private static final Pattern PUBLIC_ID = Pattern.compile("^[A-Za-z0-9/_-]{1,200}$");

    private final CloudinaryProperties props;
    private final CloudinarySigner signer;
    private final Clock clock;

    public MediaService(CloudinaryProperties props, CloudinarySigner signer, Clock clock) {
        this.props = props;
        this.signer = signer;
        this.clock = clock;
    }

    public static String exchangeFolder(java.util.UUID userId) {
        return "daze/exchanges/" + userId;
    }

    /** A signed upload slot for one image into {@code folder}. */
    public UploadTicket ticket(String folder) {
        if (!props.configured()) {
            throw new UnavailableException("photo uploads aren't set up yet");
        }
        long timestamp = clock.instant().getEpochSecond();
        String allowed = String.join(",", FORMATS);
        Map<String, String> signed = new LinkedHashMap<>();
        signed.put("allowed_formats", allowed);
        signed.put("folder", folder);
        signed.put("timestamp", Long.toString(timestamp));
        return new UploadTicket(props.uploadUrl(), props.apiKey(), timestamp, folder, allowed, signer.sign(signed), MAX_BYTES);
    }

    /**
     * Checks an upload the browser reports and returns the address to store. The public id must sit directly under
     * {@code folderPrefix}, use only safe characters, and carry Cloudinary's signature over {@code public_id} and
     * {@code version}. The address is built here, never taken from the browser.
     */
    public String verify(UploadedImage img, String folderPrefix) {
        if (!props.configured()) {
            throw new UnavailableException("photo uploads aren't set up yet");
        }
        if (img == null || img.publicId() == null || img.format() == null || img.signature() == null || img.version() <= 0) {
            throw unverified();
        }
        String id = img.publicId();
        String format = img.format();
        if (!id.startsWith(folderPrefix + "/") || !PUBLIC_ID.matcher(id).matches() || id.contains("//") || id.endsWith("/")
                || !FORMATS.contains(format)) {
            throw unverified();
        }
        Map<String, String> signed = Map.of("public_id", id, "version", Long.toString(img.version()));
        if (!signer.matches(signed, img.signature())) {
            throw unverified();
        }
        String url = "https://res.cloudinary.com/" + props.cloudName() + "/image/upload/f_auto,q_auto/v" + img.version() + "/" + id + "." + format;
        if (!ImageUrls.allowed(url, props.cloudName())) {
            throw unverified();
        }
        return url;
    }

    private static BadRequestException unverified() {
        return new BadRequestException(UNVERIFIED);
    }
}
