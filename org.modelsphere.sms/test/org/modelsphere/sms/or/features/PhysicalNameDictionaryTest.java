package org.modelsphere.sms.or.features;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PhysicalNameDictionaryTest {

    @TempDir
    Path folder;

    @Test
    void readsAccentedWords() throws Exception {
        Path file = folder.resolve("dictionary.srd");
        Files.writeString(file, "DIC=test\n// comment\nemploy\u00e9=emp\u00e9\n");

        PhysicalNameDictionary dictionary = new PhysicalNameDictionary();
        assertEquals(PhysicalNameDictionary.VALID_DICTIONARY, dictionary.load(file.toFile()));
        assertEquals("emp\u00e9", dictionary.getAbbreviation("employ\u00e9"));
    }

    @Test
    void rejectsFileWithoutHeader() throws Exception {
        Path file = folder.resolve("dictionary.srd");
        Files.writeString(file, "employee=emp\n");
        assertEquals(PhysicalNameDictionary.NONVALID_DICTIONARY,
                new PhysicalNameDictionary().load(file.toFile()));
    }
}
