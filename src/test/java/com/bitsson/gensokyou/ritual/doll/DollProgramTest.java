package com.bitsson.gensokyou.ritual.doll;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DollProgramTest {
    @Test
    void compilesAndExpandsRepeatWithAnImmutableTypedInstructionList() {
        DollProgram program = compile("""
                {"version":1,"name":"supply","steps":[
                  {"op":"repeat","times":3,"body":[
                    {"op":"wait","ticks":20},
                    {"op":"take","dx":-2,"dy":1,"dz":4,"id":"minecraft:stone","count":2}
                  ]},
                  {"op":"notify","text":"done"}
                ]}
                """, 20);

        assertEquals(1, program.version());
        assertEquals("supply", program.name());
        assertEquals(7, program.instructions().size());
        assertEquals(10, program.upperBound());
        assertEquals(new DollProgram.Wait(20), program.instructions().get(0));
        assertEquals(new DollProgram.Transfer(DollProgram.TransferDirection.TAKE,
                -2, 1, 4, "minecraft:stone", 2), program.instructions().get(1));
        assertEquals(new DollProgram.Notify("done"), program.instructions().get(6));
        assertThrows(UnsupportedOperationException.class,
                () -> program.instructions().add(new DollProgram.Wait(1)));
    }

    @Test
    void compilesEveryOperationAndPricesCraftByBatchCount() {
        DollProgram program = compile("""
                {"version":1,"name":"all","steps":[
                  {"op":"put","dx":0,"dy":-1,"dz":2,"id":"gensokyou:thread","count":4},
                  {"op":"menu_take","dx":3,"dy":0,"dz":-5,"id":"minecraft:iron_ingot","count":2,"slot":2},
                  {"op":"menu_put","dx":3,"dy":0,"dz":-5,"id":"minecraft:coal","count":1,"slot":0},
                  {"op":"swap","slot":9,"hand":"right"},
                  {"op":"craft","id":"minecraft:stick","count":3},
                  {"op":"wait","ticks":40},
                  {"op":"notify","text":"ok"}
                ]}
                """, 13);

        assertEquals(13, program.upperBound());
        assertEquals(new DollProgram.Transfer(DollProgram.TransferDirection.PUT,
                0, -1, 2, "gensokyou:thread", 4), program.instructions().get(0));
        assertEquals(new DollProgram.MenuTransfer(DollProgram.TransferDirection.TAKE,
                3, 0, -5, "minecraft:iron_ingot", 2, 2), program.instructions().get(1));
        assertEquals(new DollProgram.MenuTransfer(DollProgram.TransferDirection.PUT,
                3, 0, -5, "minecraft:coal", 1, 0), program.instructions().get(2));
        assertEquals(new DollProgram.Swap(9, DollProgram.Hand.RIGHT), program.instructions().get(3));
        assertEquals(new DollProgram.Craft("minecraft:stick", 3), program.instructions().get(4));
    }

    @Test
    void expansionCostIsCheckedAgainstTheProvidedBudget() {
        JsonObject input = json("""
                {"version":1,"name":"cost","steps":[
                  {"op":"repeat","times":4,"body":[{"op":"craft","id":"minecraft:stick","count":2}]}
                ]}
                """);

        assertEquals(8, DollProgram.compile(input, 8).upperBound());
        assertThrows(DollProgram.CompileException.class, () -> DollProgram.compile(input, 7));
        assertThrows(DollProgram.CompileException.class, () -> DollProgram.compile(input, -1));
    }

    @Test
    void rejectsUnknownFieldsWrongTypesAndNonIntegralValues() {
        assertBad("{\"version\":1,\"name\":\"x\",\"steps\":[{\"op\":\"wait\",\"ticks\":1,\"extra\":0}]}");
        assertBad("{\"version\":1.5,\"name\":\"x\",\"steps\":[{\"op\":\"wait\",\"ticks\":1}]}");
        assertBad("{\"version\":1,\"name\":\"x\",\"steps\":[{\"op\":\"wait\",\"ticks\":\"1\"}]}");
        assertBad("{\"version\":1,\"name\":\"x\",\"extra\":true,\"steps\":[{\"op\":\"wait\",\"ticks\":1}]}");
        assertBad("{\"version\":2,\"name\":\"x\",\"steps\":[{\"op\":\"wait\",\"ticks\":1}]}");
    }

    @Test
    void rejectsInvalidTransferSwapCraftAndTextValues() {
        assertBad("{\"version\":1,\"name\":\"x\",\"steps\":[{\"op\":\"take\",\"dx\":0,\"dy\":0,\"dz\":0,\"id\":\"stone\",\"count\":1}]}");
        assertBad("{\"version\":1,\"name\":\"x\",\"steps\":[{\"op\":\"put\",\"dx\":0,\"dy\":0,\"dz\":0,\"id\":\"minecraft:stone\",\"count\":0}]}");
        assertBad("{\"version\":1,\"name\":\"x\",\"steps\":[{\"op\":\"swap\",\"slot\":10,\"hand\":\"left\"}]}");
        assertBad("{\"version\":1,\"name\":\"x\",\"steps\":[{\"op\":\"swap\",\"slot\":1,\"hand\":\"Left\"}]}");
        assertBad("{\"version\":1,\"name\":\"x\",\"steps\":[{\"op\":\"craft\",\"id\":\"minecraft:stick\",\"count\":0}]}");
        assertBad("{\"version\":1,\"name\":\"x\",\"steps\":[{\"op\":\"menu_take\",\"dx\":0,\"dy\":0,\"dz\":0,\"id\":\"minecraft:iron_ingot\",\"count\":1,\"slot\":3}]}");
        assertBad("{\"version\":1,\"name\":\"x\",\"steps\":[{\"op\":\"notify\",\"text\":\"\"}]}");
    }

    @Test
    void rejectsRepeatDepthAndExpandedInstructionLimit() {
        JsonObject tooDeep = json("{\"version\":1,\"name\":\"x\",\"steps\":[{\"op\":\"wait\",\"ticks\":1}]}");
        for (int i = 0; i <= DollProgram.MAX_REPEAT_DEPTH; i++) {
            JsonObject repeat = new JsonObject();
            repeat.addProperty("op", "repeat");
            repeat.addProperty("times", 1);
            repeat.add("body", tooDeep.getAsJsonArray("steps"));
            JsonObject nested = new JsonObject();
            nested.addProperty("version", 1);
            nested.addProperty("name", "x");
            nested.add("steps", new com.google.gson.JsonArray());
            nested.getAsJsonArray("steps").add(repeat);
            tooDeep = nested;
        }
        JsonObject finalTooDeep = tooDeep;
        assertThrows(DollProgram.CompileException.class, () -> DollProgram.compile(finalTooDeep, 100));

        assertThrows(DollProgram.CompileException.class, () -> compile("""
                {"version":1,"name":"x","steps":[{"op":"repeat","times":4097,
                  "body":[{"op":"wait","ticks":1}]}]}
                """, Integer.MAX_VALUE));
    }

    @Test
    void rejectsWorkPointBoundsThatCannotFitThePublicIntApi() {
        assertThrows(DollProgram.CompileException.class, () -> compile("""
                {"version":1,"name":"x","steps":[
                  {"op":"craft","id":"minecraft:stick","count":2147483647},
                  {"op":"wait","ticks":1}
                ]}
                """, Integer.MAX_VALUE));
    }

    @Test
    void compiledProgramDoesNotDependOnSubsequentJsonMutation() {
        JsonObject input = json("{\"version\":1,\"name\":\"x\",\"steps\":[{\"op\":\"notify\",\"text\":\"before\"}]}");
        DollProgram program = DollProgram.compile(input, 1);
        input.getAsJsonArray("steps").get(0).getAsJsonObject().addProperty("text", "after");

        assertEquals("before", assertInstanceOf(DollProgram.Notify.class,
                program.instructions().getFirst()).text());
        assertFalse(program.instructions().isEmpty());
        assertTrue(program.upperBound() > 0);
    }

    private static DollProgram compile(String source, int budget) {
        return DollProgram.compile(json(source), budget);
    }

    private static JsonObject json(String source) {
        return JsonParser.parseString(source).getAsJsonObject();
    }

    private static void assertBad(String source) {
        assertThrows(DollProgram.CompileException.class, () -> compile(source, Integer.MAX_VALUE));
    }
}
