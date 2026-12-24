package org.modelsphere.jack.baseDb.db.xml;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Field;
import java.nio.file.Path;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;

class XMLFileWriterTest {

    @Test
    void writesTheEncodingDeclaredInTheProlog(@TempDir Path folder) throws Exception {
        String text = "\u00e9\u0153\u20ac\u65e5";
        Field prolog = XMLBuilder.class.getDeclaredField("PROLOG");
        prolog.setAccessible(true);

        Path file = folder.resolve("export.xml");
        try (XMLFileWriter writer = new XMLFileWriter(file.toString(), false)) {
            writer.writeln((String) prolog.get(null), true);
            writer.writeln("<name>" + text + "</name>", true);
        }

        Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(file.toFile());
        assertEquals(text, document.getDocumentElement().getTextContent());
    }
}
