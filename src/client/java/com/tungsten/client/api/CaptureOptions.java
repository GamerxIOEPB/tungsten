package com.tungsten.client.api;

/** Optional programmatic capture behavior for API consumers. */
public final class CaptureOptions {
    public static final boolean DEFAULT_PAUSE_WHEN_INACTIVE = true;
    public static final boolean DEFAULT_WRITE_REPORT = false;

    private final boolean pauseWhenInactive;
    private final boolean writeReport;

    private CaptureOptions(Builder builder) {
        this.pauseWhenInactive = builder.pauseWhenInactive;
        this.writeReport = builder.writeReport;
    }

    public static CaptureOptions defaults() {
        return builder().build();
    }

    public static Builder builder() {
        return new Builder();
    }

    public boolean pauseWhenInactive() {
        return pauseWhenInactive;
    }

    public boolean writeReport() {
        return writeReport;
    }

    public static final class Builder {
        private boolean pauseWhenInactive = DEFAULT_PAUSE_WHEN_INACTIVE;
        private boolean writeReport = DEFAULT_WRITE_REPORT;

        private Builder() {
        }

        public Builder pauseWhenInactive(boolean pauseWhenInactive) {
            this.pauseWhenInactive = pauseWhenInactive;
            return this;
        }

        public Builder writeReport(boolean writeReport) {
            this.writeReport = writeReport;
            return this;
        }

        public CaptureOptions build() {
            return new CaptureOptions(this);
        }
    }
}
