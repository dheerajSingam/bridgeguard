package io.bridgeguard.artifact;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static io.bridgeguard.artifact.ArtifactResolver.Failure.MALFORMED_METADATA;
import static io.bridgeguard.artifact.ArtifactResolver.Failure.UNSUPPORTED_METADATA;
import static io.bridgeguard.artifact.ArtifactResolver.ResolutionException;

final class XmlPlist {
    private XmlPlist() {}

    static Map<String, Object> read(Path path) throws IOException {
        try (InputStream input = Files.newInputStream(path)) {
            byte[] magic = input.readNBytes(8);
            if (new String(magic, StandardCharsets.US_ASCII).equals("bplist00")) {
                return readBinary(path);
            }
        }
        return readXml(path, path);
    }

    private static Map<String, Object> readBinary(Path path) throws IOException {
        Path plutil = Path.of("/usr/bin/plutil");
        if (!System.getProperty("os.name").equals("Mac OS X") || !Files.isExecutable(plutil)) {
            throw new ResolutionException(UNSUPPORTED_METADATA, "Binary plist requires macOS plutil: " + path);
        }
        Path converted = Files.createTempFile("bridgeguard-plist-", ".xml");
        try {
            Process process = new ProcessBuilder(plutil.toString(), "-convert", "xml1", "-o", "-", "--", path.toString())
                    .redirectOutput(converted.toFile())
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            try {
                if (!process.waitFor(15, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                    throw malformed(path, "plutil conversion timed out");
                }
            } catch (InterruptedException interrupted) {
                process.destroyForcibly();
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted while converting property list", interrupted);
            }
            if (process.exitValue() != 0) {
                throw malformed(path, "plutil could not convert binary property list");
            }
            return readXml(converted, path);
        } finally {
            Files.deleteIfExists(converted);
        }
    }

    private static Map<String, Object> readXml(Path xml, Path source) throws IOException {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            factory.setExpandEntityReferences(false);
            factory.setXIncludeAware(false);
            var builder = factory.newDocumentBuilder();
            builder.setErrorHandler(new DefaultHandler());
            var document = builder.parse(xml.toFile());
            if (document.getDoctype() != null && document.getDoctype().getInternalSubset() != null) {
                throw malformed(source, "Internal DTD subsets are unsupported");
            }
            Element root = document.getDocumentElement();
            List<Element> children = elements(root, source);
            if (!root.getTagName().equals("plist") || children.size() != 1
                    || !children.get(0).getTagName().equals("dict")) {
                throw malformed(source, "Expected a plist containing a dictionary");
            }
            return dictionary(children.get(0), source);
        } catch (ParserConfigurationException | SAXException error) {
            throw new ResolutionException(MALFORMED_METADATA, "Invalid XML plist: " + source, error);
        }
    }

    private static Map<String, Object> dictionary(Element element, Path source) throws ResolutionException {
        List<Element> items = elements(element, source);
        Map<String, Object> values = new LinkedHashMap<>();
        if (items.size() % 2 != 0) {
            throw malformed(source, "Dictionary must contain key/value pairs");
        }
        for (int i = 0; i < items.size(); i += 2) {
            if (!items.get(i).getTagName().equals("key")) {
                throw malformed(source, "Expected dictionary key");
            }
            String key = scalar(items.get(i), source);
            if (values.putIfAbsent(key, value(items.get(i + 1), source)) != null) {
                throw malformed(source, "Duplicate property list key: " + key);
            }
        }
        return values;
    }

    private static Object value(Element element, Path source) throws ResolutionException {
        return switch (element.getTagName()) {
            case "dict" -> dictionary(element, source);
            case "array" -> {
                List<Object> result = new ArrayList<>();
                for (Element child : elements(element, source)) {
                    result.add(value(child, source));
                }
                yield result;
            }
            case "string" -> scalar(element, source);
            // Hold other scalar types separately so that required string fields
            // cannot accidentally be populated with integers or other types.
            case "integer", "real", "true", "false", "date", "data" ->
                    new OtherScalar(element.getTagName(), scalar(element, source));
            default -> throw malformed(source, "Unsupported property list value: " + element.getTagName());
        };
    }

    private static String scalar(Element element, Path source) throws ResolutionException {
        for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child.getNodeType() != Node.TEXT_NODE && child.getNodeType() != Node.CDATA_SECTION_NODE
                    && child.getNodeType() != Node.COMMENT_NODE) {
                throw malformed(source, "Expected a scalar plist value");
            }
        }
        return element.getTextContent();
    }

    private static List<Element> elements(Element element, Path source) throws ResolutionException {
        List<Element> result = new ArrayList<>();
        for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element value) {
                result.add(value);
            } else if (child.getNodeType() != Node.COMMENT_NODE
                    && (child.getNodeType() != Node.TEXT_NODE || !child.getTextContent().isBlank())) {
                throw malformed(source, "Unexpected property list content");
            }
        }
        return result;
    }

    private static ResolutionException malformed(Path path, String message) {
        return new ResolutionException(MALFORMED_METADATA, message + ": " + path);
    }

    private record OtherScalar(String type, String value) {}
}
