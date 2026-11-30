package com.bitsson.gensokyou.ritual.model;

import com.bitsson.gensokyou.testkit.ModelRitualBaselineSnapshot;
import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** Explicit one-shot pre-refactor capture. Not a JUnit test; CREATE_NEW forbids refresh-by-test. */
public final class CaptureModelRitualBaseline {
    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Pass a new output path");
        JsonObject data = new JsonObject();
        for (var layout : ModelRitualLayout.all()) data.add(layout.id().toString(), ModelRitualBaselineSnapshot.layout(layout));
        Path output = Path.of(args[0]);
        Files.createDirectories(output.toAbsolutePath().getParent());
        Files.writeString(output, ModelRitualBaselineSnapshot.json(data), StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
        System.out.println("Captured original model layout semantics: " + data.size() + " layouts -> " + output);
    }
}
