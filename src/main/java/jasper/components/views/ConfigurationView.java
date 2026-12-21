/*
 * Copyright (c) 2027 Mark S. Kolich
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

package jasper.components.views;

import jasper.entities.api.response.ApiResponse;

import java.util.List;

import static com.google.common.base.Preconditions.checkNotNull;

/**
 * The configuration page: every setting, in sections, as Jasper started with it.
 *
 * <p>Part of what Remote Manager shows, as JSON the Vue front end draws the page from; sizes and
 * times come formatted for display. Built by {@code ConfigSummary}.
 */
public record ConfigurationView(
        List<Section> sections) implements ApiResponse {

    public ConfigurationView {
        checkNotNull(sections, "sections cannot be null.");
    }

    /**
     * A group of settings.
     */
    public record Section(
            String name,
            List<Setting> settings) {

        public Section {
            checkNotNull(name, "name cannot be null.");
            checkNotNull(settings, "settings cannot be null.");
        }

    }

    /**
     * One setting.
     *
     * <p>{@code key}: the full config key, e.g. {@code jasper.imap.hello-name}. {@code label}: what
     * it is, in words. {@code value}: its value, formatted for reading (never a secret).
     * {@code source}: where the value came from: "default", the config file's name (e.g.
     * "jasper.conf"), or "system properties".
     */
    public record Setting(
            String key,
            String label,
            String value,
            String source) {

        public Setting {
            checkNotNull(key, "key cannot be null.");
            checkNotNull(label, "label cannot be null.");
            checkNotNull(value, "value cannot be null.");
            checkNotNull(source, "source cannot be null.");
        }

    }

}
