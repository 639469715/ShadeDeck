package com.shadedeck.app;

/** One user-selected app. The id is stable across reordering so its virtual screen survives moves. */
final class DeckEntry {
    int id;
    String pkg;
    String label;
    String activity;

    DeckEntry(int id, String pkg, String label, String activity) {
        this.id = id;
        this.pkg = pkg;
        this.label = label;
        this.activity = activity;
    }

    DeckEntry copy() {
        return new DeckEntry(id, pkg, label, activity);
    }
}
