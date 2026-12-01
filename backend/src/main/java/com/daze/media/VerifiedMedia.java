package com.daze.media;

/** An upload the server has checked: the address to store and, for a video, the address of its still frame. */
public record VerifiedMedia(String url, String posterUrl) {}
