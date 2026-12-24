package org.modelsphere.jack.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class StringUtilTest {

    @Test
    void replacesHtmlSpecialCharacters() {
        assertEquals("a&copy;b&reg;c&lt;d&gt;e&amp;f&quot;",
                StringUtil.replaceHTMLSpecialCharacters("a\u00a9b\u00aec<d>e&f\""));
    }
}
