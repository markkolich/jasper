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

import com.typesafe.config.Config;
import com.typesafe.config.ConfigFactory;
import jasper.components.views.ConfigurationView;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

public final class ConfigSummaryTest {

    @TempDir
    private Path dir_;

    /**
     * Each setting says where its value came from: the config file, or Jasper's defaults.
     */
    @Test
    public void namesWhereEachValueCameFromTest() throws Exception {
        final ConfigurationView configuration = summarize("""
                jasper.imap.hello-name = "mail.example.com"
                jasper.imap.tls { enabled = true, keystore = "/foobar/jasper.p12", password = "hunter2" }
                """);

        assertEquals(new ConfigurationView.Setting("jasper.imap.hello-name",
                "Server name, in greetings, profiles and headers", "mail.example.com", "jasper.conf"),
                setting(configuration, "jasper.imap.hello-name"));

        final ConfigurationView.Setting localDomains = setting(configuration, "jasper.smtp.local-domains");
        assertEquals("localhost", localDomains.value());
        assertEquals("default", localDomains.source());

        // Left out, so nothing set it: the default.
        final ConfigurationView.Setting privateKey = setting(configuration, "jasper.imap.tls.private-key");
        assertEquals("none", privateKey.value());
        assertEquals("default", privateKey.source());

        final ConfigurationView.Setting imaps = setting(configuration, "jasper.imap.imaps-bind");
        assertEquals("127.0.0.1:1993", imaps.value());
    }

    /**
     * The TLS password is only ever "set", and users only appear by name: never a password hash.
     */
    @Test
    public void neverShowsASecretTest() throws Exception {
        final ConfigurationView configuration = summarize("""
                jasper.imap.tls { enabled = true, keystore = "/foobar/jasper.p12", password = "hunter2" }
                jasper.users = [ { username = "zed", password = "$2a$04$foobarfoobarfoobarfoobar" } ]
                """);

        final ConfigurationView.Setting password = setting(configuration, "jasper.imap.tls.password");
        assertEquals("set", password.value());
        assertEquals("jasper.conf", password.source());

        final ConfigurationView.Setting users = setting(configuration, "jasper.users");
        assertEquals("1: zed", users.value());

        final String everything = configuration.toString();
        assertFalse(everything.contains("hunter2"), everything);
        assertFalse(everything.contains("$2a$"), everything);
    }

    /**
     * Without TLS, the implicit TLS listeners don't run, whatever addresses they are given.
     */
    @Test
    public void implicitTlsListenersAreOffWithoutTlsTest() throws Exception {
        final ConfigurationView configuration = summarize("");

        assertEquals("off", setting(configuration, "jasper.imap.tls.enabled").value());
        assertEquals("not listening: TLS is off", setting(configuration, "jasper.imap.imaps-bind").value());
        assertEquals("not listening: TLS is off", setting(configuration, "jasper.smtp.smtps-bind").value());
        assertEquals("none", setting(configuration, "jasper.imap.tls.password").value());
        assertEquals("none", setting(configuration, "jasper.users").value());
    }

    private ConfigurationView summarize(
            final String file) throws Exception {
        final Path conf = dir_.resolve("jasper.conf");
        Files.writeString(conf, file, StandardCharsets.UTF_8);

        final Config defaults = ConfigFactory.parseResources("application.conf");
        final Config config = ConfigFactory.parseFile(conf.toFile())
                .withFallback(defaults)
                .resolve();

        final JasperConfig jasperConfig = Mockito.mock(JasperConfig.class);
        Mockito.when(jasperConfig.getJasperConfig()).thenReturn(config.getConfig("jasper"));

        return new ConfigSummary(jasperConfig).getConfiguration();
    }

    private static ConfigurationView.Setting setting(
            final ConfigurationView configuration,
            final String key) {
        for (final ConfigurationView.Section section : configuration.sections()) {
            for (final ConfigurationView.Setting setting : section.settings()) {
                if (key.equals(setting.key())) {
                    return setting;
                }
            }
        }

        throw new AssertionError("No setting " + key + " in: " + configuration);
    }

}
