package org.modelsphere.jack.preference;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PropertiesSetTest {
    // e acute, oe ligature, euro sign, Japanese character
    private static final String VALUE = "/home/\u00e9\u0153\u20ac\u65e5";

    @TempDir
    Path folder;

    @Test
    void keepsAccentsAndFollowingEntriesAfterSaving() {
        File file = folder.resolve("preferences").toFile();
        PropertiesSet saved = new PropertiesSet(file);
        saved.setProperty(String.class, "directory", VALUE);
        saved.setProperty(String.class, "zlast", "end");
        saved.save();

        PropertiesSet loaded = new PropertiesSet(file);
        assertEquals(VALUE, loaded.getProperty(String.class, "directory"));
        assertEquals("end", loaded.getProperty(String.class, "zlast"));
    }

    @Test
    void readsUtf8File() throws Exception {
        Path file = folder.resolve("preferences");
        Files.writeString(file, "java.lang.String.directory=" + VALUE + "\r\n",
                StandardCharsets.UTF_8);
        assertEquals(VALUE,
                new PropertiesSet(file.toFile()).getProperty(String.class, "directory"));
    }
}
