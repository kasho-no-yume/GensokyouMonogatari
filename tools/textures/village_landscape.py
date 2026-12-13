"""Finished, untinted 16px tiles for the village. The same swatches color the export previews."""
import textwrap

TEXES = {}
COLORS = {}


def tile(name, pattern, colors):
    path = 'block/village/' + name
    TEXES[path] = textwrap.dedent(pattern).split()
    palette = dict(zip('abcdefg', [tuple(bytes.fromhex(c)) for c in colors.split()], strict=False))
    globals()['PAL_' + path.replace('/', '_')] = palette
    COLORS[name] = palette['c']


earth = """
ccbcccccddcccccc ccccccdddcbccccc cddcccccccccbccc cdeedcccccccbbcc
ccddcbbbcccccccc ccccccbccddccccc bcccccccddcccccb ccddccccccccccbc
cddcccccccbccccc ccccccccccbbccdd cccbccdddcbbcccd ccabbcddedcccccc
cccbcbbbcccddccc cccccccccccdcccb bcccccccbbcccccb dcccddcccccccccc
"""
grass = """
bcccbccdddccbbcb ccdcdcbccddcabcc ddccdabcccbccdcc ccbccbbddccccedc
ccdbbcccdcccddcc cecbcdcccbbccccd ddcbbdcccaabcbdc ccccccbbbbbccedd
ccbdcdabcbcdccdc cbcedcbbcccedcbc cccddccdcccddcbb dcccccdedcccbcbc
cbcbbbcddcccdbcc cccabccccdbcddcb cccbbbddcdccccdb ddcbbdcdccccbccc
"""
foliage = """
bbccdcedccbbcbcc cddcddcbbacddccc ceedcbcbaabdecdb cddccbbcbbcdddbb
bcdbacdddcccbcba abbabcdeccbaabcd dccbabcddbbabbcd deccbabcbcdcbbdc
ddccdddccdeddcbc bbccdeddccddbbcb abcccdccccbbacdb bbcbbabbaabbcddc
cdccbaabbcdcdded edcbcbbcdedcbcdd ccccdcddcccaabcb cbbccdcbabcbbacd
"""
wood = """
bbcdccdcabbccdcc cbccdcdbbbcddccb cbcccdcbcbcdcbbc cbbcddcbcbcccbcc
dbbcdccbbabccdcc dbbcdcbccbaccdcc cbccdcbcdcbbcddc cbcddbbcdcbbcddc
cbcccabcccbcccdc dbccabcccbcdbccc dcbcbccdbbcddbcc dcbcbccdbacddbcc
cccbaccbcbbdccbc bcccacdbcbbcdcbc bcdcbccbccbcdcbc bcccbcdcabcccdcc
"""
tile('trodden', earth, '937756 a58a64 b49770 bfa47d caae81')
tile('grass', grass, '626238 787a40 92934f a6a85c babd74')
tile('moss', grass, '475334 5b693e 76834e 8d925a 9d9e67')
tile('leaves', '''
ccbcbdcccbcccbbb ecbbeedcbbcccbdc deceebcdccbacdec cdccbbcccbacccdd
bcbbcbddbbbccecc ccbcbdeedcccbcbb bddcccedbccaccbb becacdcbbcdccbcc
cebbabccbeedcdcc dcccbbcccddcdeec cccdedbabbcbbedc ccbddcccabbbcccd
cbcccbccddccbcdb debccbbceccbcbbc ddcbbbcdecbbccbc bbcbddcccbcddccb
''', '655033 776139 8d7947 b48743 d6a653')
tile('pebbles', '''
cccddccbbcccccbb bcdeedccccbccccc cccbbccbcdedcccd ccbbccddcbbcccdc
cccbccbbcbcccdcc dccbcbbcccccbbcc cbbcccccbccdcccc bbccccccbddebccc
cccdedcccbbbcddb ccdddbbccccccbbb bcbbccccdccdbccc ccccccbcccdddccc
ccdcccbbccbbbccd cdedcbcccbcccdec ccbbcccdedcccbbc bcccbbccbbccdccc
''', '696356 857b67 9f937d b6a995 cec1ad')
tile('path', earth, '655438 826738 9c8049 b29655 bfa26d')
tile('mud', earth, '59442e 665638 735d3f 876b47 997757')
tile('water', '''
cccbccccccccdddc cccccddcccccbbcc bbbbcccccbbccccc ccccccbbbccccccc
ccddcccccccccccb ccccccdddeedcccc ccccbcccccccccbb bccccccbbbbbcccb
ccccddcccccccccc ccccbccccccccccc dccccccdddccccdd ccbbbbcccccccccc
cccccccbbccccccc cccddccccccccbbb bbccccccccbbbccc ccccccddcccccccc
''', '385555 496761 5e8074 809b85 adc8a0')
for name, values in {
    'zelkova':'283925 364d28 4c692e 64883c 80a147', 'fruit':'314423 465428 647c34 799246 9cac51',
    'willow':'354e30 456537 668944 7ea457 98bd67', 'pine':'1b372c 294b37 386044 4c7353 669257',
    'plum':'852d36 ac4753 d97576 efaa9a ffd7bb', 'shrub':'31412a 445934 63763c 899449 9fba60',
}.items():
    tile(name, foliage, values)
tile('persimmon', '''
bbccdcedccbbcbcc cddcddcbbacddccc ceedcbcbaabdecdb cddccbbcbbeffdbb
bcdbacdddcfffgba abbabcdeccgfggcd dccbabcddbbabbcd deccbabcbcdcbbdc
ddccdddccdeddcbc bbccdeddecddbbcb abcccdeffgbbacdb bbcbbaffffbbcddc
cdccbaagggdcdded edcbcbbcdedcbcdd ccccdcddcccaabcb cbbccdcbabcbbacd
''', '314423 465428 647c34 799246 ffa132 e86b19 b9440f')
for name, values in {
    'bark':'312319 493628 584333 6c5036 856440', 'cedar':'4e321c 654328 895834 a67446 c48d54',
    'straw':'81542d ae763d c5924d dfb261 f4d885', 'bamboo':'526030 6b753a 8d9246 a4aa59 b3c978',
    'rice':'526332 74883a 99ae43 bfc650 f2db75', 'reeds':'314f33 49693a 5c823f 759447 9cbf58',
}.items():
    tile(name, wood, values)
for name, values in {
    'tile':'222732 32333b 444953 575b64 6e7780', 'stone':'565347 68675c 827f71 999581 bbb59c',
    'clay':'773d27 8a482e a85e3e bc724a ce8250', 'vermilion':'6e2019 972d20 bd3e27 cf5138 ed6e45',
    'indigo':'222638 2e384f 3c5271 515c7d 5e759c', 'linen':'a3957d b3a590 d0c4ac dfcfb6 efe3c9',
    'gold':'b35e21 d18634 edab4e ffce6b ffeb9a', 'lilac':'685888 8273a4 a392c6 c2abdb e1d7f4',
}.items():
    tile(name, earth, values)
tile('ofuda', '''
bbbbbbbbbbbbbbbb bddddddddddddddb bdeeeeeeeeeeeedb bdeccceeeecccedb
bdeceeeeeeeecedb bdeeeeccccdceedb bdeeeeeccceeeedb bdeeecccccceeedb
bdeeececcedeecdb bdeeccccccccdedb bdeeececcceeeedb bdeeecececeeeedb
bdececededeecedb bdeccceeeecccedb bdeeeeeeeeeeeedb bddddddddddddddb
''', '4d3424 805431 b83220 edc990 f7e3ba')
tile('news', '''
dddddddddddddddd deeeeeeeeeeeeeed debbbebbbbecbbed decebebbbeecbeed debbbecbbbeebbed
deeeeeeeeeeeeeed debbbbbecccbcced decbcccebeebeced debeebcebbbbcced deebbbceceececed
deeeeeeeeeeeeeed deccbecbbbcbcced debbeebecbeebced deccbecccbbccced deeeeeeeeeeeeeed dddddddddddddddd
''', '362715 3c3632 776659 b6a187 e6d7b9')
