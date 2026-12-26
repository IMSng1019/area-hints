package areahint.titleeditor;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.DefaultHandler;

/** 只读取静态矢量节点。禁止 DTD、外部实体、脚本和外部资源，解析过程没有文件或网络回调。 */
final class TitleSvgXml extends DefaultHandler {
    static final String NAMESPACE = "http://www.w3.org/2000/svg";
    static final String XLINK = "http://www.w3.org/1999/xlink";
    static final String META = "areas-hint-vectors-v1";

    static final class Element {
        final String tag;
        final Map<String, String> attributes = new HashMap<>();
        final List<Element> children = new ArrayList<>();
        String inline;

        Element(String tag) { this.tag = tag; }

        String attr(String name, String fallback) { return attributes.getOrDefault(name, fallback); }
        boolean has(String name) { return attributes.containsKey(name); }
    }

    Element root;
    private final Map<String, Element> ids = new HashMap<>();
    private final Deque<Element> stack = new ArrayDeque<>();
    private final StringBuilder metadata = new StringBuilder();
    private final StringBuilder styles = new StringBuilder();
    private int count;

    static TitleSvgXml read(byte[] data) throws IOException {
        TitleSvgXml handler = new TitleSvgXml();
        try {
            SAXParserFactory factory = SAXParserFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setValidating(false);
            factory.setXIncludeAware(false);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            XMLReader reader = factory.newSAXParser().getXMLReader();
            reader.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            reader.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            reader.setEntityResolver(handler);
            reader.setErrorHandler(handler);
            reader.setContentHandler(handler);
            reader.parse(new InputSource(new ByteArrayInputStream(data)));
        } catch (ParserConfigurationException | SAXException | UnsupportedOperationException invalid) {
            throw new IOException("svg_invalid", invalid);
        }
        if (handler.root == null) throw new IOException("svg_invalid");
        new TitleSvgCss(handler.styles.toString()).apply(handler.root);
        return handler;
    }

    String metadata() { return metadata.toString(); }

    Element resolve(String ref) {
        if (!ref.startsWith("#") || ref.length() < 2) throw new IllegalArgumentException("svg_unsupported");
        Element element = ids.get(ref.substring(1));
        if (element == null) throw new IllegalArgumentException("svg_invalid");
        return element;
    }

    @Override public InputSource resolveEntity(String publicId, String systemId) throws SAXException {
        throw new SAXException("external reference");
    }

    @Override public void processingInstruction(String target, String data) throws SAXException {
        throw new SAXException("processing instruction");
    }

    static boolean property(String key) {
        switch (key) {
            case "fill": case "fill-opacity": case "fill-rule": case "color":
            case "stroke": case "stroke-opacity": case "stroke-width": case "stroke-linecap": case "stroke-linejoin":
            case "stop-color": case "stop-opacity": case "opacity": case "display": case "visibility":
                return true;
            default: return false;
        }
    }

    static void attribute(Element element, String key, String value) {
        if (key.startsWith("aria-") || key.startsWith("data-")) return;
        if (key.equals("class") && value.length() > 1024) throw new IllegalArgumentException("svg_limit");
        if (!property(key)) switch (key) {
            case "id": case "class": case "version": case "role": case "focusable": case "viewBox":
            case "preserveAspectRatio": case "width": case "height": case "transform": case "d": case "points":
            case "x": case "y": case "rx": case "ry": case "r": case "cx": case "cy": case "x1": case "x2":
            case "y1": case "y2": case "fx": case "fy": case "offset": case "gradientUnits": case "spreadMethod":
            case "gradientTransform": case "mask": case "maskUnits": case "maskContentUnits": case "clip-path":
            case "clipPathUnits": case "clip-rule": case "shape-rendering": case "color-interpolation": break;
            case "type":
                if (!element.tag.equals("style") || !value.equals("text/css")) throw new IllegalArgumentException("svg_unsupported");
                break;
            case "href":
                if (!value.startsWith("#") || value.length() > 256) throw new IllegalArgumentException("svg_unsupported");
                break;
            default: throw new IllegalArgumentException("svg_unsupported");
        }
        // 即使隐藏的节点也只允许本文件内的片段引用。
        if (value.toLowerCase(Locale.ROOT).contains("url(") && !value.matches("url\\(#[\\p{L}\\p{N}_.:-]+\\)"))
            throw new IllegalArgumentException("svg_unsupported");
        element.attributes.put(key, value);
    }

    @Override public void startElement(String uri, String tag, String name, Attributes attributes) {
        if (!uri.isEmpty() && !NAMESPACE.equals(uri)) throw new IllegalArgumentException("svg_unsupported");
        if (++count > 4096 || stack.size() >= 32 || attributes.getLength() > 64)
            throw new IllegalArgumentException("svg_limit");
        switch (tag) {
            case "svg": case "g": case "defs": case "title": case "desc": case "metadata": case "style": case "symbol":
            case "linearGradient": case "radialGradient": case "stop": case "clipPath": case "mask":
            case "use": case "path": case "rect": case "circle": case "ellipse": case "line":
            case "polyline": case "polygon": break;
            default: throw new IllegalArgumentException("svg_unsupported");
        }
        Element element = new Element(tag);
        if (stack.isEmpty()) {
            if (root != null || !"svg".equals(tag)) throw new IllegalArgumentException("svg_invalid");
            root = element;
        } else {
            Element parent = stack.peek();
            if ("svg".equals(tag) || !container(parent.tag)) throw new IllegalArgumentException("svg_unsupported");
            parent.children.add(element);
        }
        stack.push(element);
        for (int i = 0; i < attributes.getLength(); i++) {
            String key = attributes.getLocalName(i), namespace = attributes.getURI(i);
            if (!namespace.isEmpty()) {
                if (XMLConstants.XML_NS_URI.equals(namespace) && ("space".equals(key) || "lang".equals(key))) continue;
                if (!(XLINK.equals(namespace) && "href".equals(key))) throw new IllegalArgumentException("svg_unsupported");
            }
            String value = attributes.getValue(i).trim();
            if ("style".equals(key)) element.inline = value;
            else attribute(element, key, value);
        }
        String id = element.attr("id", "");
        if (!id.isEmpty() && (id.length() > 255 || ids.put(id, element) != null))
            throw new IllegalArgumentException("svg_invalid");
    }

    private static boolean container(String tag) {
        return "svg".equals(tag) || "g".equals(tag) || "defs".equals(tag) || "symbol".equals(tag) || "linearGradient".equals(tag)
                || "radialGradient".equals(tag) || "mask".equals(tag) || "clipPath".equals(tag);
    }

    @Override public void endElement(String uri, String local, String name) { stack.pop(); }

    @Override public void characters(char[] ch, int start, int length) {
        if (stack.isEmpty()) return;
        Element current = stack.peek();
        if ("style".equals(current.tag)) {
            if (styles.length() + length > 65536) throw new IllegalArgumentException("svg_limit");
            styles.append(ch, start, length);
        } else if ("metadata".equals(current.tag)) {
            if (META.equals(current.attr("id", ""))) metadata.append(ch, start, length);
        } else if (!"title".equals(current.tag) && !"desc".equals(current.tag)) {
            for (int i = start; i < start + length; i++)
                if (!Character.isWhitespace(ch[i])) throw new IllegalArgumentException("svg_invalid");
        }
    }
}
