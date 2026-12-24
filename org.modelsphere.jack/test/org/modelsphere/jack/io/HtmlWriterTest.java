package org.modelsphere.jack.io;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// Characters are written as Unicode escapes so that a file conversion cannot damage them again.
class HtmlWriterTest {

    @ParameterizedTest
    @CsvSource({ "\u00a9,&copy;", "\u00ae,&reg;", "\u00e2,&acirc;", "\u00e0,&agrave;",
            "\u00e7,&ccedil;", "\u00ea,&ecirc;", "\u00e8,&egrave;", "\u00e9,&eacute;",
            "\u00eb,&euml;", "\u00ee,&icirc;", "\u00ef,&iuml;", "\u00f4,&ocirc;",
            "\u00fb,&ucirc;", "\u00f9,&ugrave;", "<,&lt;", ">,&gt;", "&,&amp;" })
    void convertsSpecialCharacters(String character, String entity) throws Exception {
        HtmlWriter writer = new HtmlWriter();
        writer.write("a" + character + "b");
        assertEquals("a" + entity + "b", writer.toString());
    }
}
