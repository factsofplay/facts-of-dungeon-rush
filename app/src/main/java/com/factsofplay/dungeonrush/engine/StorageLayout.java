package com.factsofplay.dungeonrush.engine;

import java.util.List;

/**
 * Where the app keeps what it stores (Store). Android writes a whole preferences file again on every apply(), so the
 * main preferences hold only small values (the build, the last Pick One, the settings) and are written at once. The
 * large texts that grow with every Pick One live in their own files (TEXT_DIR, one file a key, TextFiles) and are
 * written together every PendingWrites.FLUSH_MS. The opponent profiles have their own preferences file. Before 1.1.16
 * all of them were in the main preferences; StorageMove takes them out once.
 */
public final class StorageLayout {
    /** The main preferences: the build (build_v1), the last Pick One (lastPick) and the settings. */
    public static final String MAIN_PREFS = "factsofplay";
    /** The opponent profiles, written at once like before, apart from the main preferences. */
    public static final String OPPONENT_PREFS = "factsofplay_opponents";
    /** The folder under the app's files that holds the large texts. */
    public static final String TEXT_DIR = "texts";
    /** The large texts: the Pick One history (a JSON array), the log, the PvP results and the OCR behind the log lines. */
    public static final List<String> TEXTS = List.of("history", "log", "fights", "ocrFrames");
    /** The opponent profiles, their items, their pet levels and my results against them. */
    public static final List<String> OPPONENT_KEYS = List.of("opponents", "oppItems", "oppPets", "oppResults");

    private StorageLayout() {}

    /** The file name of a large text. */
    public static String fileName(String key) {
        return key + ".txt";
    }
}
