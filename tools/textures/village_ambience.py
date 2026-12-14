"""Local village sprites. Grounded poses share the last row as their contact line."""

PAL = {
    ".": None, "K": (48, 40, 37), "D": (91, 65, 56), "B": (151, 104, 76),
    "L": (205, 184, 157), "W": (249, 239, 212), "Y": (239, 197, 103),
    "R": (194, 99, 87), "G": (105, 156, 88), "C": (112, 193, 207),
    "P": (78, 105, 165), "F": (255, 249, 163), "T": (209, 125, 61),
    "O": (245, 169, 83), "H": (241, 241, 234), "S": (187, 195, 195),
    "A": (135, 154, 162), "V": (68, 105, 61), "M": (174, 192, 72),
    "i": (252, 225, 90, 55), "j": (239, 213, 62, 120),
}

EMPTY = "................"
TEXES = {
    "entity/village_ambience/cat": [EMPTY] * 8 + [
        "..K....K.KKKKK..", "..KK..KKKOTOOOK.", "..KRKKRKOTTOTOTK", ".KOOTTOOKOOTTOOK",
        ".KKKWWKKKOOOKTTK", "..KWWRWWKWWKOTOK", ".KWWLLLLLLKOTTK.", ".KKKKKKKKKKKKK..",
    ],
    "entity/village_ambience/cat_alert": [EMPTY] * 5 + [
        "..K....K........", "..KK..KK........", "..KRKKRK........", ".KOOTTOOKKKKKK..",
        ".KOWWWOOKOTOOOK.", ".KKWWWWKKTTOTOTK", "..KWWRWWKOOTTOOK", "..KWWWWLKOOOKTTK",
        "..KOWWWLKWWKOTOK", ".KWWLLLLLLKOTTK.", ".KKKKKKKKKKKKK..",
    ],
    "entity/village_ambience/sparrow": [EMPTY] * 4 + [
        "....KKKK........", "...KBTBBK.......", "..KWBKLLK.......", "KYYKKWWWBK......",
        "..KKWWKDBBK.....", "...KWWBTTBDK....", "...KLLWDBLBDKKK.", "....KLLLDDDDDBBK",
        ".....KKKKKKKKKK.", "......D..D......", "......D..D......", ".....DD.DD......",
    ],
    "entity/village_ambience/sparrow_wing": [EMPTY] * 2 + [
        "............KK..", "..........KKDK..", "....KKKK.KBBDK..", "...KBTBBKDTBDK..",
        "..KWBKLLKBBLDK..", "KYYKKWWWBDLDK...", "..KKWWKDBBDK....", "...KWWBTTBDK....",
        "...KLLWDBLBDKKK.", "....KLLLDDDDDBBK", ".....KKKKKKKKKK.", "......D..D......",
        "......D..D......", ".....DD.DD......",
    ],
    "entity/village_ambience/butterfly_a": [EMPTY] * 2 + [
        ".KKK........KKK.", "KWWPK.K..K.KPWWK", "KCCCCK.KK.KCCCCK", "KCPCCCKKKKCCCPCK",
        ".KCCPPKYYKPPCCK.", "..KKKKKYYKKKKK..", "..KCCPKKKKPCCK..", ".KCWCCKYYKCCWCK.",
        ".KPCCPKKKKPCCPK.", "..KPPK....KPPK..", "..KKK......KKK..", "..K..........K..",
    ] + [EMPTY] * 2,
    "entity/village_ambience/butterfly_b": [EMPTY] * 2 + [
        "....KK....KK....", "...KWPK..KPWK...", "...KCCK..KCCK...", "...KPCKKKKCPK...",
        "....KPKYYKPK....", "....KKKYYKKK....", "....KCKKKKCK....", "....KWKYYKWK....",
        "....KCKKKKCK....", ".....K....K.....", ".....K....K.....", ".....K....K.....",
    ] + [EMPTY] * 2,
    "entity/village_ambience/smoke": [EMPTY] * 2 + [
        ".....HHHS.......", "....HHHHSS......", "....HHHHSSSS....", ".....HHHHHSSS...",
        "...HHHHHHHSSS...", "..HHHHHHSSSSA...", "..HHHHHSSSSAA...", "...SSSSSSSSA....",
        ".....SSSSSA.....", "......SSAA......", ".....SSA........", ".....AA.........",
    ] + [EMPTY] * 2,
    "entity/village_ambience/leaf": [EMPTY] * 3 + [
        "...........MMV..", "........MMMMGV..", "......MMMGGGGV..", ".....MMGGGVGGV..",
        "....MMGGGVGGV...", "....MGGGVGGGV...", "....GGGVGGGV....", "....VGVGGVV.....",
        "....VVVVV.......", "...V............", "..V.............",
    ] + [EMPTY] * 2,
    "entity/village_ambience/firefly": [EMPTY] * 2 + [
        "......iiii......", "....iiiiiiii....", "...iiijjjjiii...", "...iijFFFFjii...",
        "..iijFFFFFFjii..", "..iijFFWWFFjii..", "..iijFFWWFFjii..", "..iijFFFFFFjii..",
        "...iijFFFFjii...", "...iiijjjjiii...", "....iiiiiiii....", "......iiii......",
    ] + [EMPTY] * 2,
}
