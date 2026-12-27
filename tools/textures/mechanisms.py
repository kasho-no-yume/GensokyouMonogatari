"""16 px mechanism faces. Puzzle colors multiply the white enamel, not the silhouette.

Double bezels are for use targets; continuous bands are signals or walking surfaces.
The v1 tree instruments have baked amber/verdigris finishes, including the raised dial marks.
"""

PAL = {
    '.': (21, 19, 37), ':': (50, 46, 72), '-': (95, 86, 106),
    'o': (169, 158, 164), '+': (231, 224, 213), '#': (255, 255, 255),
    'g': (210, 144, 73), 'G': (255, 224, 142), 'b': (66, 35, 36),
    'r': (149, 48, 74), 'v': (129, 113, 207), 't': (42, 98, 96),
    'a': (126, 240, 221), 's': (161, 94, 52), 'w': (83, 51, 42),
}

# Silk knots, pointed brass corners and green copper clamps, respectively.
MOON = """
.vv---o##o---vv.
v#o..:....:..o#v
vo|ov
-.|.-
-.|.-
-:|:-
o.|.o
#.|.#
#.|.#
o.|.o
-:|:-
-.|.-
-.|.-
vo|ov
v#o..:....:..o#v
.vv---o##o---vv.
"""
WING = """
Gggbrrb..brrbggG
gGg...brrb...gGg
gg|gg
b.|.b
r.|.r
r.|.r
bb|bb
.r|r.
.r|r.
bb|bb
r.|.r
r.|.r
b.|.b
gg|gg
gGg...brrb...gGg
Gggbrrb..brrbggG
"""
RING = """
wwsgGGgttgGGgsww
wgGts..tt..stGgw
sG|Gs
gt|tg
Gs|sG
G.|.G
g.|.g
tt|tt
tt|tt
g.|.g
G.|.G
Gs|sG
gt|tg
sG|Gs
wgGts..tt..stGgw
wwsgGGgttgGGgsww
"""


def inset(frame, glyph):
    rows = frame.split()
    center = glyph.split()
    assert len(center) == 12 and all(len(s) == 12 for s in center), glyph
    return rows[:2] + [edge.replace('|', line) for edge, line in zip(rows[2:14], center)] + rows[14:]


def band(half):
    rows = half.split()
    return rows + rows[::-1]


TEXES = {
    # Eientei: crescent with a four-point star; the seven hands-on trials each have a different emblem.
    'block/eientei_seal': inset(MOON, """
        ....-++..... ...o##:..... ..+##:..o... .o##-..o#o..
        .###..o###o. :##+...o#o.. :##+....o...
        .###-.....:. .o###o...-+. ..+######+..
        ...o####o... .....::.....
    """),
    'block/eientei_compass': inset(MOON, """
        .....##..... ....-##-.... ....+##+.... ...:####:...
        .-o##::##o-. ####:vv:#### ####:vv:#### .-o##::##o-.
        ...:####:... ....+##+.... ....-##-.... .....##.....
    """),
    'block/eientei_medicine': inset(MOON, """
        ...o####o... ...+####+... ....+..+.... ....+..+....
        ...+#..#+... ..+#....#+.. .+#.:oo:.#+. .##oo#####+.
        .##+######+. .+########o. ..+######o.. ...oooooo...
    """),
    'block/eientei_stars': inset(MOON, """
        .....oo..... ...o+##+o... ..+#-..-#+.. .o#..::..#o.
        .+-..++..-+. o#.:+##+:.#o o#.:+##+:.#o .+-..++..-+.
        .o#..::..#o. ..+#-..-#+.. ...o+##+o... .....oo.....
    """),
    'block/eientei_bowl': inset(MOON, """
        ............ ....o++o.... ...o####o... ...+####+...
        ....o++o.... ............ ############ +::::::::::+
        .+########+. ..o######o.. ....-++-.... ...+####+...
    """),
    'block/eientei_branch': inset(MOON, """
        .....++..... ....+##+.... ....o##o.... .oo..++..oo.
        +##+.++.+##+ o##o.++.o##o ..++.++.++.. ...#+##+#...
        ....####.... .....##..... .....++..... ....o##o....
    """),
    'block/eientei_dragon': inset(MOON, """
        ...+....+... ..o#....#o.. ..+#+..+#+.. ...+####+...
        .:+#-..-#+:. .o#-.##.-#o. .+#.####.#+. ..#o.##.o#..
        ..-#+..+#-.. ...o####o... ....-++-.... .....::.....
    """),
    'block/eientei_swallow': inset(MOON, """
        #:........:# ##o......o## +###:..:###+ .+###oo###+.
        ..o######o.. ....####.... .....##..... ....+##+....
        ...+#..#+... ..oo....oo.. .:........:. ............
    """),
    'block/eientei_clue': band("""
        +ooooo++++ooooo+ o++####++####++o o+#++######++#+o o#+##########+#o
        o#+###++++###+#o o####+oooo+####o +###+oo++oo+###+ ++##+o+##+o+##++
    """),
    'block/eientei_ears': """
        o+###o::::o###+o o###o:....:o###o +##+..+..+..+##+ ###o.##..##.o###
        ###+.##..##.+### ####.##..##.#### o###:##..##:###o o+##o::--::o##+o
        o+##o:####:o##+o o###.+#++#+.###o ###o.#::::#.o### ##+..o####o..+##
        ##+..:o++o:..+## ###o..::::..o### o###o......o###o o+###o::::o###+o
    """.split(),
    'block/eientei_robe': """
        ..oo........oo.. :o##o..#...o##o: .:oo..+#-...oo:. .....-###:.....:
        ...:.+###+...o.. ..-#o####+:..#:. ..+#####o..-+#o. .o#####+..o###+.
        .+####+..o####+. .+####..:#####o. .o####o.:o####-. .:+####++####o..
        ..:o########+... ...:-o####o-.... .:...:oooo:...:. oo++oo::::oo++oo
    """.split(),
    # Scarlet Mansion: a bat-shaped door crest, a bob, a grimoire, an escapement, a drop and a mirror.
    'block/scarlet_seal': inset(WING, """
        ............ ....o..o.... .+..#..#..+. ###.####.###
        ####:##:#### .+########+. .###+##+###. .#..####..#.
        ....:##:.... .....++..... .....oo..... ............
    """),
    'block/scarlet_pendulum': inset(WING, """
        .##########. ...oo##oo... .....##..... .....++.....
        .....++..... ....+##+.... ...+#oo#+... ..+#o++o#+..
        ..+#o++o#+.. ...+#oo#+... ....+##+.... .....::.....
    """),
    'block/scarlet_elements': inset(WING, """
        ............ .+++....+++. .###o..o###. +#::#++#::#+
        +#oo:##:oo#+ +#:::##:::#+ +#oo:##:oo#+ +#:::##:::#+
        +####++####+ .---+##+---. .....oo..... ............
    """),
    'block/scarlet_gear': inset(WING, """
        .....++..... .o+..##..+o. .+########+. ..##o--o##..
        ..#o.::.o#.. +##-:##:-##+ +##-:##:-##+ ..#o.::.o#..
        ..##o--o##.. .+########+. .o+..##..+o. .....++.....
    """),
    'block/scarlet_mist': inset(WING, """
        .....++..... .....##..... ....+##+.... ....####....
        ...+####+... ..o######o.. ..####o###.. .+#++##o##+.
        .+#oo#####o. ..+######o.. ...o####o... ....:oo:....
    """),
    'block/scarlet_mirror': inset(WING, """
        ....o++o.... ...#+..+#... ..#+..+.+#.. .#+..+.+.+#.
        .#..+.+...#. .#.+.+..+.#. .#..+..+..#. .#+...+..+#.
        ..#+....+#.. ...+####+... .....##..... ...+####+...
    """),
    'block/scarlet_clue': band("""
        o+++++####+++++o +o###++##++###o+ +#o###+##+###o#+ +##o++####++o##+
        +##+o######o+##+ ++#+##+oo+##+#++ #++##+o##o+##++# ######+##+######
    """),
    'block/scarlet_cog': band("""
        .---o:+##+:o---. -+++o.+##+.o+++- -+#o--oooo--o#+- -+o-.::::::.-o+-
        oo-.:++++++:.-oo :.-:+#oooo#+:-.: ++o:+o:..:o+:o++ ##o:+o.oo.o+:o##
    """),
    'block/scarlet_beam': band("""
        o++++o....o++++o +####+.::.+####+ +#####+..+#####+ +o+####++####+o+
        ++:+########+:++ o++:+######+:++o .o+:.+####+.:+o. ..o+:.+##+.:+o..
    """),
    'block/scarlet_gap': """
        #+............+# +:.....++.....:+ .....-####-..... ....+######+....
        ...+########+... ..+###+..+###+.. .+###:....:###+. .+#+...++...+#+.
        .::..-####-..::. ....+######+.... ...+########+... ..+###+..+###+..
        .+###:....:###+. .+#+........+#+. +::..........::+ #+............+#
    """.split(),
    # Old survey branch: the relief bars of the dial run across a blank lacquer field.
    'block/forest_water_dial': inset(RING, """
        ..gaaaaaag.. .g:......:g. s:........:s g..........g
        t..........t t..........t t..........t t..........t
        g..........g s:........:s .g:......:g. ..gaaaaaag..
    """),
    'block/forest_dial_inlay': band("""
        GGGGGGGGGGGGGGGG G##############G G##############G G##############G
        G##############G G##############G G##############G G##############G
    """),
    'block/forest_main_reward': inset(RING, """
        ...g.aa.g... ...g.aa.g... .g.GgaagG.g. .g..gGGg..g.
        .GGg.GG.gGG. ...gGGGGg... .....GG..... .....GG.....
        ....gGGg.... ..gGgaagGg.. .gG.a..a.Gg. g..a....a..g
    """),
    'block/forest_side_reward': inset(RING, """
        ..gg..gg.... .G##gg##gg.. .GttG#aG##g. .Ga.GaaGttG.
        .G.aGttG.aG. .G.tG.aGa.G. .Ga.Ga.Gt.G. .GatGt.G.aG.
        .G##gg##gtG. .gggGGgg##G. .....g..ggg. ............
    """),
    'block/forest_cache_open': inset(RING, """
        .....aa..... ..t..aa..t.. .tat.aa.tat. ..t..aa..t..
        ....t##t.... aaaa####aaaa aaaa####aaaa ....t##t....
        ..t..aa..t.. .tat.aa.tat. ..t..aa..t.. .....aa.....
    """),
    'block/forest_watermark': band("""
        wwssggGggGggssww wsgGt......tGgsw sgtaat....taatgs gttaat....taattg
        Gt.at......ta.tG g.taa......aat.g t.a##aaaaaa##a.t ta############at
    """),
    'block/forest_guard_seal': band("""
        wsggwwwggwwwggsw sGwwggsGGsggwwGs gw.g...gg...g.wg g.g...sGGs...g.g
        w...sgGaaGgs...w w.sgGa....aGgs.w wgGga..GG..agGgw gGga..G##G..agGg
    """),
    'block/forest_emitter': band("""
        sGGs..t..t..sGGs GggG.tt..tt.GggG g..g.ta..at.g..g ss..tra..art..ss
        .sg.trraarrt.gs. ..gg.rrrrrr.gg.. tt..grr##rrg..tt aa...g####g...aa
    """),
    # Inverse Rain Court: iris wheel, surveying frame, lens, chart, blossom, return spiral.
    'block/inverse_rain_wheel': inset(RING, """
        ....o##o.... ..o##++##o.. .o#+.++.+#o. .#+#.++.#+#.
        o#..####..#o #+++#..#+++# #+++#..#+++# o#..####..#o
        .#+#.++.#+#. .o#+.++.+#o. ..o##++##o.. ....o##o....
    """),
    'block/inverse_rain_bridge': inset(RING, """
        .....++..... ....+##+.... ....####.... ...+#..#+...
        ...#+..+#... ..+#.++.#+.. ..#..##..#.. .+#..++..#+.
        .#........#. +##########+ ..oo....oo.. .++......++.
    """),
    'block/inverse_rain_lens': inset(RING, """
        ...o####o... ..+#-..-#+.. .+#.:oo:.#+. o#.o##..o.#o
        #-.##....o-# #.o#...+...# #...+...#o.# #-o....##.-#
        o#.o..##o.#o .+#.:oo:.#+. ..+#-..-#+.. ...o####o...
    """),
    'block/inverse_rain_archive': inset(RING, """
        ..o######o.. .+##+..+##+. .+#o.##.o#+. ..#+....+#..
        ..#o.##.o#.. ..#+....+#.. ..#o.oo.o#.. ..#+....+#..
        .+##++++##+. +#::####::#+ .+########+. ..::::::::..
    """),
    'block/inverse_rain_flower': inset(RING, """
        .....oo..... ....+##+.... .::.+##+.::. +##+o++o+##+
        .###:..:###. .++:.##.:++. ..:+.##.+:.. ..##o..o##..
        .+###++###+. .o#+.++.+#o. ....:++:.... .....oo.....
    """),
    'block/inverse_rain_return': inset(RING, """
        ...:o##o:... ..+######+.. .#+:....:+#. o#...++...#o
        +#..+##:..#+ ##...o##..## +#....##..#+ o#...+#+..#o
        .#..+##:..#. ...+##++.... ..#######... ...+##++....
    """),
    'block/inverse_rain_float': band("""
        tt..o:....:o..tt tt..o:....:o..tt tt..o:....:o..tt t+############+t
        o##############o +##oo++++++oo##+ #++o+######+o++# #++o###oo###o++#
    """),
    'block/inverse_rain_mark': band("""
        .:--:......:--:. .:--:..++..:--:. .:--:.+##+.:--:. .:--:o####o:--:.
        .:--:######:--:. ................ ++++########++++ ######++++######
    """),
    'block/inverse_rain_track': band("""
        tt..s:....:s..tt tt..s:....:s..tt tt..s:....:s..tt tt..g:....:g..tt
        tt..g:....:g..tt tt..s:....:s..tt aa..s:....:s..aa tt..g:....:g..tt
    """),
    'block/inverse_rain_signal': band("""
        ss...tt++tt...ss sg..t.o##o.t..gs ...t.o####o.t... ..t.+######+.t..
        .t.+########+.t. t.o####++####o.t t+####+oo+####+t +####+o##o+####+
    """),
    'block/inverse_rain_echo': band("""
        ...s........s... ..g...+..+...g.. .s...++..++...s. ....++....++....
        ..o.+..++..+.o.. .o.++.+##+.++.o. .+.++.####.++.+. .+.++.####.++.+.
    """),
    'block/inverse_rain_vein': band("""
        ::--:.+##+.:--:: :-oo-.+##+.-oo-: -o++o.+##+.o++o- -o+#+o+##+o+#+o-
        :-o+##+##+##+o-: ..:o+######+o:.. +++++######+++++ #######++#######
    """),
    'block/inverse_rain_gill': band("""
        -o++o--oo--o++o- +###+++##+++###+ ##+###+##+###+## #+-o+######+o-+#
        #-:--+####+--:-# +:.-o:++++:o-.:+ o.-++o:oo:o++-.o -:+##+o--o+##+:-
    """),
    'block/inverse_rain_cap': band("""
        oooo+++##+++oooo +#####+##+#####+ #+oo++####++oo+# +oo--o++++o--oo+
        o-oo--oooo--oo-o o+ooooo--ooooo+o +##+oo+oo+oo+##+ +++oo++##++oo+++
    """),
    'block/inverse_rain_rest': band("""
        ..:o+######+o:.. .:o##+:..:+##o:. :o#+...oo...+#o: o#+..o++++o..+#o
        +#..+#o::o#+..#+ #+.o#-....-#o.+# #:..#..++..#..:# #..:+.####.+:..#
    """),
    'block/inverse_rain_sentry': band("""
        Gg............gG g...:..oo..:...g ..:..-+##+-..:.. .:..o#++++#o..:.
        .:.o+o....o+o.:. ..:#..o##o..#:.. .-+o.o####o.o+-. o##..##..##..##o
    """),
}
