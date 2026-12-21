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

package jasper.components.config;

import com.google.common.collect.ImmutableList;
import com.typesafe.config.Config;
import com.typesafe.config.ConfigObject;
import com.typesafe.config.ConfigOrigin;
import com.typesafe.config.ConfigValue;
import curacao.annotations.Component;
import curacao.annotations.Injectable;
import jasper.components.views.ConfigurationView;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Every setting, for Remote Manager's Configuration page and {@code /api/v1/admin/config}: each
 * with where its value came from (Jasper's defaults, the config file, or system properties).
 *
 * <p>Secrets are never shown: the TLS password only as set or not, and the users only by name,
 * never their password hashes. The configuration is read once at startup, so this is built once
 * too.
 */
@Component
public final class ConfigSummary {

    /**
     * Where the defaults live: {@code src/main/resources/application.conf}.
     */
    private static final String DEFAULTS_RESOURCE = "application.conf";
    private static final String DEFAULT = "default";
    private static final String PREFIX = "jasper.";
    private static final String ON = "on";
    private static final String OFF = "off";
    private static final String NONE = "none";
    private static final String UNLIMITED = "unlimited";
    private static final String WITHOUT_TLS = "not listening: TLS is off";
    private static final String USERNAME_PROP = "username";

    private final Config config_;
    private final ConfigurationView configuration_;

    @Injectable
    public ConfigSummary(
            final JasperConfig jasperConfig) {
        config_ = jasperConfig.getJasperConfig();
        final boolean tls = config_.getBoolean("imap.tls.enabled");
        configuration_ = new ConfigurationView(ImmutableList.of(
                new ConfigurationView.Section("Remote Manager and the HTTP API", ImmutableList.of(
                        setting("http.allowed-hosts", "Answers requests addressed to",
                                list(config_.getStringList("http.allowed-hosts"))),
                        setting("vite.dev-server", "Pages loaded from", devServer()),
                        setting("dev-mode", "Stack traces in error responses", onOff(config_.getBoolean("dev-mode"))))),
                new ConfigurationView.Section("IMAP", ImmutableList.of(
                        setting("imap.bind", "IMAP, with STARTTLS, on", list(config_.getStringList("imap.bind"))),
                        setting("imap.imaps-bind", "IMAPS, implicit TLS, on",
                                tls ? list(config_.getStringList("imap.imaps-bind")) : WITHOUT_TLS),
                        setting("imap.hello-name", "Server name, in greetings, profiles and headers",
                                config_.getString("imap.hello-name")),
                        setting("imap.require-ssl", "Passwords refused until the connection is encrypted",
                                onOff(config_.getBoolean("imap.require-ssl"))),
                        setting("imap.connection-limit", "Connections, at most",
                                limit(config_.getInt("imap.connection-limit"))),
                        setting("imap.connection-limit-per-ip", "Connections from one address, at most",
                                limit(config_.getInt("imap.connection-limit-per-ip"))))),
                new ConfigurationView.Section("Mail submission (SMTP)", ImmutableList.of(
                        setting("smtp.bind", "SMTP, with STARTTLS, on", list(config_.getStringList("smtp.bind"))),
                        setting("smtp.smtps-bind", "SMTPS, implicit TLS, on",
                                tls ? list(config_.getStringList("smtp.smtps-bind")) : WITHOUT_TLS),
                        setting("smtp.local-domains", "Mail delivered for",
                                list(config_.getStringList("smtp.local-domains"))))),
                new ConfigurationView.Section("TLS", ImmutableList.of(
                        setting("imap.tls.enabled", "TLS", onOff(tls)),
                        setting("imap.tls.keystore", "Keystore", optional("imap.tls.keystore")),
                        setting("imap.tls.keystore-type", "Keystore type", config_.getString("imap.tls.keystore-type")),
                        setting("imap.tls.certificates", "Certificate chain, PEM", optional("imap.tls.certificates")),
                        setting("imap.tls.private-key", "Private key, PEM", optional("imap.tls.private-key")),
                        setting("imap.tls.password", "Password", config_.hasPath("imap.tls.password") ? "set" : NONE))),
                new ConfigurationView.Section("Mailboxes", ImmutableList.of(
                        setting("mailboxes.defaults", "Folders every user gets",
                                list(config_.getStringList("mailboxes.defaults"))),
                        setting("mailboxes.special-use", "Special-use folders", specialUse()))),
                new ConfigurationView.Section("Users", ImmutableList.of(
                        setting("users", "Accounts at startup", users())))));
    }

    public ConfigurationView getConfiguration() {
        return configuration_;
    }

    /**
     * In words, where a value came from: "default" for Jasper's own {@code application.conf}, the
     * name of the config file that set it, or the configuration library's description (such as
     * "system properties").
     */
    /* package */ static String source(
            final ConfigOrigin origin) {
        if (DEFAULTS_RESOURCE.equals(origin.resource())) {
            return DEFAULT;
        }

        if (origin.filename() != null) {
            final Path file = Path.of(origin.filename());
            return String.valueOf(file.getFileName());
        }

        return origin.resource() != null ? origin.resource() : origin.description();
    }

    /**
     * A setting, with where its value came from. A setting with no value at all (an optional one
     * left out) has nothing to come from, and counts as the default.
     */
    private ConfigurationView.Setting setting(
            final String path,
            final String label,
            final String value) {
        final String source;
        if (config_.hasPath(path)) {
            final ConfigValue configValue = config_.getValue(path);
            source = source(configValue.origin());
        } else {
            source = DEFAULT;
        }

        return new ConfigurationView.Setting(PREFIX + path, label, value, source);
    }

    private String optional(
            final String path) {
        return config_.hasPath(path) ? config_.getString(path) : NONE;
    }

    private String devServer() {
        final String devServer = config_.getString("vite.dev-server");
        return devServer.isBlank() ? "this server: the bundles built into Jasper" : devServer;
    }

    private String specialUse() {
        final ConfigObject specialUse = config_.getObject("mailboxes.special-use");
        if (specialUse.isEmpty()) {
            return NONE;
        }

        return specialUse.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(ConfigSummary::folderAndRole)
                .collect(Collectors.joining(", "));
    }

    private String users() {
        final List<? extends Config> users = config_.getConfigList("users");
        if (users.isEmpty()) {
            return NONE;
        }

        final List<String> usernames = users.stream()
                .map(user -> user.getString(USERNAME_PROP))
                .collect(ImmutableList.toImmutableList());

        return users.size() + ": " + String.join(", ", usernames);
    }

    private static String folderAndRole(
            final Map.Entry<String, ConfigValue> entry) {
        final ConfigValue role = entry.getValue();
        return entry.getKey() + " (" + role.unwrapped() + ")";
    }

    private static String onOff(
            final boolean value) {
        return value ? ON : OFF;
    }

    private static String limit(
            final int limit) {
        return limit > 0 ? String.valueOf(limit) : UNLIMITED;
    }

    private static String list(
            final List<String> values) {
        return values.isEmpty() ? NONE : String.join(", ", values);
    }

}
