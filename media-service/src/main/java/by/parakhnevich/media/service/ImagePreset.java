package by.parakhnevich.media.service;

import by.parakhnevich.media.service.exception.BadRequestException;

import java.util.Locale;

/**
 * Target sizes for images displayed by the web client. Dimensions match the largest
 * rendered size at 2x pixel density; {@code crop} presets are center-cropped to the
 * display aspect ratio, {@code PHOTO} keeps the full frame within a max edge.
 */
public enum ImagePreset {

    /** Round user/artist avatars; largest render is 224px. */
    AVATAR("avatar", 512, 512, true, "photo/avatars/"),
    /** Square release/playlist/band/album covers; artwork viewer goes up to 680px. */
    COVER("cover", 1024, 1024, true, "photo/covers/"),
    /** Movie, series and season posters (2:3 cards). */
    POSTER("poster", 600, 900, true, "photo/posters/"),
    /** Movie/series hero backdrops (16:9, heavily dimmed). */
    BACKDROP("backdrop", 1600, 900, true, "photo/backdrops/"),
    /** Square photo grid previews and photo album covers. */
    THUMB("thumb", 640, 640, true, "photo/thumbnails/"),
    /** Full-size gallery photos shown in the lightbox. */
    PHOTO("photo", 2048, 2048, false, "photo/originals/");

    private final String value;
    private final int width;
    private final int height;
    private final boolean crop;
    private final String prefix;

    ImagePreset(String value, int width, int height, boolean crop, String prefix) {
        this.value = value;
        this.width = width;
        this.height = height;
        this.crop = crop;
        this.prefix = prefix;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public boolean crop() {
        return crop;
    }

    public String prefix() {
        return prefix;
    }

    /** Null or blank keeps the historic thumbnail behaviour. */
    public static ImagePreset from(String preset) {
        if (preset == null || preset.isBlank()) {
            return THUMB;
        }
        String normalized = preset.trim().toLowerCase(Locale.ROOT);
        for (ImagePreset candidate : values()) {
            if (candidate.value.equals(normalized)) {
                return candidate;
            }
        }
        throw new BadRequestException("Unknown image preset: " + preset);
    }
}
