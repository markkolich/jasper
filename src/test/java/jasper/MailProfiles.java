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

package jasper;

import com.google.common.collect.Maps;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;

/**
 * Reads the Apple configuration profiles ({@code .mobileconfig}, an XML property list) the admin
 * UI hands out, the way a device would: as XML, so a profile that isn't well formed fails here.
 */
public final class MailProfiles {

    private static final String MAIL_PAYLOAD = "com.apple.mail.managed";
    private static final String CERTIFICATE_PAYLOAD = "com.apple.security.root";

    private MailProfiles() {
    }

    /**
     * The profile's one Mail payload: each key with its string or integer value, or
     * {@code true} / {@code false}.
     */
    public static Map<String, String> accountPayload(
            final String mobileconfig) throws Exception {
        return payload(mobileconfig, MAIL_PAYLOAD)
                .orElseThrow(() -> new AssertionError("No mail payload in: " + mobileconfig));
    }

    /**
     * The certificate the profile installs, DER encoded, if it carries one.
     */
    public static Optional<byte[]> certificate(
            final String mobileconfig) throws Exception {
        return payload(mobileconfig, CERTIFICATE_PAYLOAD)
                .map(payload -> Base64.getMimeDecoder().decode(payload.get("PayloadContent")));
    }

    private static Optional<Map<String, String>> payload(
            final String mobileconfig,
            final String payloadType) throws Exception {
        final DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        // The DOCTYPE names a DTD on apple.com; don't go and fetch it.
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        final Document document = factory.newDocumentBuilder().parse(new InputSource(new StringReader(mobileconfig)));

        // The document nests as plist > dict > (key PayloadContent, array > dict, dict, ...).
        final Node payloads = document.getElementsByTagName("array").item(0);
        for (Node node = payloads.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element payload) {
                final Map<String, String> values = values(payload);
                if (payloadType.equals(values.get("PayloadType"))) {
                    return Optional.of(values);
                }
            }
        }

        return Optional.empty();
    }

    private static Map<String, String> values(
            final Element dict) {
        final Map<String, String> values = Maps.newLinkedHashMap();
        String key = null;
        for (Node node = dict.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (!(node instanceof Element element)) {
                continue;
            } else if ("key".equals(element.getTagName())) {
                key = element.getTextContent();
            } else {
                final String tag = element.getTagName();
                values.put(key, ("true".equals(tag) || "false".equals(tag)) ? tag : element.getTextContent());
            }
        }

        return values;
    }

}
