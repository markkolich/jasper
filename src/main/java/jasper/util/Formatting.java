/*
 * Copyright (c) 2026 Mark S. Kolich
 * https://mark.koli.ch
 *
 * Permission is hereby granted, free of charge, to any person
 * obtaining a copy of this software and associated documentation
 * files (the "Software"), to deal in the Software without
 * restriction, including without limitation the rights to use,
 * copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the
 * Software is furnished to do so, subject to the following
 * conditions:
 *
 * The above copyright notice and this permission notice shall be
 * included in all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
 * EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES
 * OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
 * NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT
 * HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING
 * FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR
 * OTHER DEALINGS IN THE SOFTWARE.
 */

package jasper.util;

import javax.annotation.Nullable;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Human readable values for the admin UI. Done in Java rather than in the front end so every
 * page formats sizes and times the same way.
 */
public final class Formatting {

    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z", Locale.US).withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter MINUTE =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US).withZone(ZoneId.systemDefault());

    private static final String[] BYTE_UNITS = {"bytes", "KB", "MB", "GB", "TB"};
    private static final double KILOBYTE = 1024.0;

    private Formatting() {
    }

    /**
     * e.g. {@code 0 bytes}, {@code 512 bytes}, {@code 12.3 KB}, {@code 4.0 MB}.
     */
    public static String bytes(
            final long bytes) {
        if (bytes < KILOBYTE) {
            return bytes + " bytes";
        }

        double value = bytes;
        int unit = 0;
        while (value >= KILOBYTE && unit < BYTE_UNITS.length - 1) {
            value /= KILOBYTE;
            unit++;
        }

        return String.format(Locale.US, "%.1f %s", value, BYTE_UNITS[unit]);
    }

    /**
     * e.g. {@code 2026-10-09 21:14:03 PDT} in the server's time zone, or {@code Never}.
     */
    public static String timestamp(
            @Nullable final Instant instant) {
        return (instant == null) ? "Never" : TIMESTAMP.format(instant);
    }

    /**
     * A time to the minute, for a table column with little room: "2026-12-12 14:41".
     */
    public static String minute(
            @Nullable final Instant instant) {
        return (instant == null) ? "Never" : MINUTE.format(instant);
    }

    /**
     * e.g. {@code 3 days, 4 hours, 12 minutes}.
     */
    public static String duration(
            final Duration duration) {
        final long days = duration.toDays();
        final int hours = duration.toHoursPart();
        final int minutes = duration.toMinutesPart();
        if (days > 0) {
            return plural(days, "day") + ", " + plural(hours, "hour") + ", " + plural(minutes, "minute");
        } else if (hours > 0) {
            return plural(hours, "hour") + ", " + plural(minutes, "minute");
        }

        return plural(minutes, "minute");
    }

    /**
     * A count with thousands separators: "1,234".
     */
    public static String count(
            final long count) {
        return String.format(Locale.US, "%,d", count);
    }

    /**
     * A count and a noun that takes an "s" for more than one: "1 day", "3 days".
     */
    public static String plural(
            final long count,
            final String noun) {
        return count(count) + " " + noun + ((count == 1) ? "" : "s");
    }

}
