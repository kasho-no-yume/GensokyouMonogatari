package com.bitsson.gensokyou.danmaku.program.playtest;

import com.bitsson.gensokyou.danmaku.program.ProgramCodec;
import com.bitsson.gensokyou.danmaku.program.author.StandardProgramOperations;
import com.bitsson.gensokyou.danmaku.program.content.BossProgramCards;
import org.junit.jupiter.api.Test;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.*;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;
import static org.junit.jupiter.api.Assertions.*;

class PlaytestCompatibilityTest {
    @Test void segmentedCurvesHaveDeterministicEvidenceAcrossNativeCheckpoints() {
        var fixture = PlaytestFixtures.curve();
        try (var s = new PlaytestSession(PlaytestRuntimeTest.diagnostic(), fixture)) {
            PlaytestRuntimeTest.act(s, "segment", Input.NEUTRAL, 11);
            try (var copy = PlaytestSession.restore(PlaytestCheckpointTest.roundTrip(s.checkpoint()), fixture)) {
                assertEquals(s.stateDigest(), copy.stateDigest());
                PlaytestRuntimeTest.act(s, "a", Input.NEUTRAL, 18);
                PlaytestRuntimeTest.act(copy, "b", Input.NEUTRAL, 18);
                assertEquals(s.stateDigest(), copy.stateDigest());
            }
        }
    }
    @Test void registeredDefinitionsRoundTripWithCurrentNativeRegistryAndCodec() {
        var limits = StandardProgramOperations.limits();
        for (var owner : BossProgramCards.all()) for (var card : owner.cards()) {
            var d = card.program().definition();
            var bytes = ProgramCodec.encode(d.id(), d.playback(), d.root(), limits);
            var decoded = ProgramCodec.decode(bytes, limits, StandardProgramOperations.registry()).definition().orElseThrow();
            assertEquals(d.hash(), decoded.hash()); assertEquals(PlaytestEvidence.formats(d), PlaytestEvidence.formats(decoded));
            assertEquals(d.schemaVersion(), ByteBuffer.wrap(bytes).getInt());
            assertArrayEquals(bytes, ProgramCodec.encode(decoded.id(), decoded.playback(), decoded.root(), limits));
        }
    }

    @Test void unknownNativeVersionKeepsProjectionReadableAndBlocksForkAndVerification() throws Exception {
        var root = PlaytestRecordingTest.root(); String id = UUID.randomUUID().toString();
        var s = new PlaytestSession(PlaytestRuntimeTest.diagnostic()); var r = new PlaytestRecord(root.resolve(id), s);
        try (s) {
            PlaytestRuntimeTest.act(s, "first", Input.NEUTRAL, 8);
            var tree = PlaytestJson.tree(s.checkpoint()).getAsJsonObject();
            var bytes = Base64.getDecoder().decode(tree.get("runtime").getAsString());
            ByteBuffer.wrap(bytes).putInt(4, Integer.MAX_VALUE);
            tree.addProperty("runtime", Base64.getEncoder().encodeToString(bytes));
            assertEquals("INCOMPATIBLE_CHECKPOINT", assertThrows(Failure.class,
                    () -> PlaytestSession.restore(PlaytestJson.GSON.fromJson(tree, PlaytestCheckpoint.class))).code());
        }
        r.flush(s);
        var original = new PlaytestReplay(root, id).manifest();
        for (var key : List.of("session", "definition", "operations", "checkpoint")) {
            var modified = original.deepCopy(); modified.getAsJsonObject("nativeFormats").addProperty(key, -1);
            Files.writeString(root.resolve(id).resolve("manifest.json"), PlaytestJson.encode(modified));
            var archive = new PlaytestReplay(root, id);
            assertEquals(8, archive.frame(8).get("tick").getAsInt());
            assertEquals("INCOMPATIBLE", archive.verify().status());
            assertTrue(assertThrows(Failure.class, archive::requireForkCompatibility).getMessage().contains("native-format-" + key));
        }
    }
}
