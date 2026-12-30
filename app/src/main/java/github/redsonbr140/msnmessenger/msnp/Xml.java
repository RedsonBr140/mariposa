package github.redsonbr140.msnmessenger.msnp;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;

/** Namespace-agnostic helpers over DOM: elements are matched by local name. */
final class Xml {
    private Xml() { }

    static Element parse(String text) throws IOException {
        if (text.contains("<!DOCTYPE") || text.contains("<!ENTITY")) throw new IOException("DTD in XML");
        try {
            return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new InputSource(new StringReader(text.trim()))).getDocumentElement();
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Malformed XML");
        }
    }

    static String name(Node n) {
        String s = n.getNodeName();
        return s.substring(s.indexOf(':') + 1);
    }

    /** All descendants with this name, in document order. */
    static List<Element> all(Element root, String name) {
        List<Element> out = new ArrayList<Element>();
        collect(root, name, out);
        return out;
    }

    private static void collect(Element e, String name, List<Element> out) {
        for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (!(n instanceof Element)) continue;
            if (name(n).equals(name)) out.add((Element) n);
            collect((Element) n, name, out);
        }
    }

    static Element first(Element root, String name) {
        List<Element> l = all(root, name);
        return l.isEmpty() ? null : l.get(0);
    }

    /** Text of the first descendant with this name, or null. */
    static String text(Element root, String name) {
        Element e = first(root, name);
        return e == null ? null : text(e);
    }

    static String text(Node e) {
        StringBuilder b = new StringBuilder();
        for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n.getNodeType() == Node.TEXT_NODE || n.getNodeType() == Node.CDATA_SECTION_NODE) b.append(n.getNodeValue());
        }
        return b.toString();
    }
}
