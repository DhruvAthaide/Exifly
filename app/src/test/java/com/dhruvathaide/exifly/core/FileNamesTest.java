package com.dhruvathaide.exifly.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

public class FileNamesTest {

    @Test
    public void fromOriginal_unsafeName_keepsOnlyTheSafePart() {
        assertEquals("_data_app_photo", FileNames.fromOriginal("../data/app/photo.jpg"));
        assertEquals("holiday", FileNames.fromOriginal("holiday.jpeg"));
    }

    @Test
    public void fromOriginal_longName_fitsTheFileSystemInAnyLanguage() {
        for (String letter : new String[] {"a", "\u0905", "\uD83D\uDE00", "x\uD83D\uDE00"}) {
            String name = FileNames.fromOriginal(letter.repeat(200) + ".jpg");
            assertTrue(letter, name.getBytes(StandardCharsets.UTF_8).length <= 200);
            assertFalse(letter, Character.isHighSurrogate(name.charAt(name.length() - 1)));
        }
    }
}
