package com.factsofplay.dungeonrush.engine;

/** TestImage for the tests of the screen handlers, which are in the package above. */
public final class RecordedImage {
    private RecordedImage() { }

    public static BadgeSampler.Pixels load(String resource) throws Exception { return TestImage.load(resource); }
}
