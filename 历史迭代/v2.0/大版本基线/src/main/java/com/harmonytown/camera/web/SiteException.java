package com.harmonytown.camera.web;

public final class SiteException extends Exception {
    private final int httpStatus;
    private final String siteStatus;

    public SiteException(int httpStatus, String siteStatus, String message) {
        super(message);
        this.httpStatus = httpStatus;
        this.siteStatus = siteStatus == null ? "" : siteStatus;
    }

    public SiteException(int httpStatus, String siteStatus, String message, Throwable cause) {
        super(message, cause);
        this.httpStatus = httpStatus;
        this.siteStatus = siteStatus == null ? "" : siteStatus;
    }

    public int httpStatus() {
        return httpStatus;
    }

    public String siteStatus() {
        return siteStatus;
    }
}
