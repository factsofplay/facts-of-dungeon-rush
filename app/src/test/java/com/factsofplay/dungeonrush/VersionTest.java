package com.factsofplay.dungeonrush;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

/**
 * The release's version, as F-Droid reads it from app/build.gradle: plain literals, versionCode one up from the last
 * release. Changed with every release.
 */
public class VersionTest {
    @Test
    public void releaseVersion() throws Exception {
        File f = new File("build.gradle").isFile() ? new File("build.gradle") : new File("app/build.gradle");
        String gradle = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        Matcher code = Pattern.compile("(?m)^\\s*versionCode = (\\d+)$").matcher(gradle);
        Matcher name = Pattern.compile("(?m)^\\s*versionName = '([0-9.]+)'$").matcher(gradle);
        assertTrue("versionCode is a plain literal", code.find());
        assertTrue("versionName is a plain literal", name.find());
        assertEquals("1.1.17", name.group(1));
        assertEquals(262, Integer.parseInt(code.group(1)));
    }
}
