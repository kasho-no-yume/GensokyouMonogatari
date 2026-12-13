"""Pixel sprites for the locally rendered human-village animals and drifting effects."""

PAL = {
    ".": None, "K": (48, 40, 37), "D": (91, 77, 69), "B": (151, 128, 111),
    "L": (205, 184, 157), "W": (239, 224, 195), "Y": (239, 197, 103),
    "R": (177, 91, 83), "G": (105, 156, 88), "C": (112, 193, 207),
    "P": (187, 135, 197), "F": (255, 238, 160),
}

TEXES = {
    "entity/village_ambience/cat": [
        "................", "................", "......K..K......", ".....KDKDK......",
        "....KBBBBBK.....", "...KBBBBBBBK....", "...KBBKBBKBBK...", "..KBBBBBBBBBBK..",
        "..KBBKBBBBKBBBK.", ".KBBBBBBBBBBBBBK", ".KBBBBBBBBBBBBBK", "KBBBBBBBBBBBBBBK",
        "KBBKKKBBBBBKKBBK", ".K...KBBBBK...K.", ".....KBBBBK.....", ".....KK..KK.....",
    ],
    "entity/village_ambience/cat_alert": [
        "................", "......K..K......", ".....KDKDK......", "....KBBBBBK.....",
        "...KBBBBBBBK....", "...KBBKBBKBBK...", "..KBBBBBBBBBBK..", "..KBBKBBBBKBBBK.",
        ".KBBBBBBBBBBBBBK", ".KBBBBBBBBBBBBBK", "KBBBBBBBBBBBBBBK", "KBBKKKBBBBBKKBBK",
        ".K...KBBBBK...K.", ".....KBBBBK.....", ".....KK..KK.....", "................",
    ],
    "entity/village_ambience/sparrow": [
        "................", "................", ".......KK.......", "......KYYK......",
        ".....KYYYYK.....", "....KYYYYYYK....", "...KYYYYYYYYK...", "..KYYYYYYYYYYK..",
        ".KYYYYYYYYYYYYK.", "KYYYYYYYYYYYYYKK", ".KYYYYYYYYYYYKKK", "..KKYYYYYYKKKK..",
        "....KK..KK......", "...K......K.....", "................", "................",
    ],
    "entity/village_ambience/sparrow_wing": [
        "................", ".......KK.......", "......KYYK......", ".....KYYYYK.....",
        "....KYYYYYYK....", "...KYYYYYYYYK...", "..KYYYYYYYYYYK..", ".KYYYYYYYYYYYYK.",
        "KYYYYYYYYYYYYYKK", ".KYYYYYYYYYYYKKK", "..KKYYYYYYKKKK..", "....KK..KK......",
        "...K......K.....", "................", "................", "................",
    ],
    "entity/village_ambience/butterfly_a": [
        "................", "..KKK......KKK..", ".KPPPK....KCCCK.", "KPPPPPK..KCCCCCK",
        "KPPPPPPKKCCCCCCK", ".KPPPPPKKCCCCCK.", "..KPPPPKKCCCCK..", "...KPPPKKCCK....",
        "....KKKKKKK.....", ".....KDKKDK.....", "......K..K......", "......K..K......",
        ".....K....K.....", "................", "................", "................",
    ],
    "entity/village_ambience/butterfly_b": [
        "................", "....KK....KK....", "...KPPK..KCCK...", "...KPPPK.KCCCK..",
        "....KPPKKCCK....", ".....KPPKCCK....", "......KPPCCK....", ".......KKKK.....",
        ".......KDKK.....", "......K....K....", "......K....K....", ".....K......K...",
        "................", "................", "................", "................",
    ],
    "entity/village_ambience/smoke": [
        "................", "......KK........", ".....KLLK.......", "....KLLLLK......",
        "....KLLLLLK.....", ".....KLLLLLK....", "......KLLLK.....", ".....KLLLLK.....",
        "....KLLLLLK.....", "....KLLLLLK.....", ".....KLLLK......", "......KK........",
        "................", "................", "................", "................",
    ],
    "entity/village_ambience/leaf": [
        "................", ".......K........", "......KGGK......", ".....KGGGGK.....",
        "....KGGGGGGK....", "...KGGGGGGGGK...", "..KGGGGGGGGGGK..", "...KGGGGGGGGK...",
        "....KGGGGGGK....", ".....KGGGGK.....", "......KGGK......", ".......KK.......",
        "........K.......", "................", "................", "................",
    ],
    "entity/village_ambience/firefly": [
        "................", "................", ".......FF.......", ".....FFFFFF.....",
        "....FFFKKFFF....", "...FFF....FFF...", "...FF......FF...", "...FF......FF...",
        "....FF....FF....", ".....FF..FF.....", ".......KK.......", "................",
        "................", "................", "................", "................",
    ],
}
