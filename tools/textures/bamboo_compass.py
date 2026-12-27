"""Bamboo Compass: stationary lacquer dial, two interchangeable needles, pivot (32, 32)."""

PAL_item_bamboo_compass_dial = {
    '.': None,
    'o': (18, 19, 35),
    'b': (125, 72, 45),
    'g': (229, 161, 67),
    'h': (255, 231, 152),
    'j': (77, 151, 133),
    't': (43, 81, 87),
    'i': (24, 40, 56),
}

# A quarter of the case, with a bamboo sprig between the inlaid cardinal marks.
_corner = [
    '................................',
    '.........................ooooooo',
    '......................ooohhhhhhh',
    '...................ooohhhggggggg',
    '.................oohhhgggbbboooo',
    '...............oohhgggbbboooojjh',
    '..............ohhgggbbooottjjjjh',
    '............oohgggbbootjjtttoooh',
    '...........ohhggbootjjtooooiiigh',
    '..........ohgggboojjtooiiiiiiigh',
    '.........ohggbbojjtooiiitiiiibgg',
    '........ohggboojtooiiiiittiiiibg',
    '.......ohggboojtooiiiiiiitiiiiib',
    '.......ohgboohtoiiiiiiiiitiiiiii',
    '......ohgboohggoiiiiiiiiiiiiiiii',
    '.....ohggbojtgggiiiiiiiiiiiiiiii',
    '.....ohgbojtooiigtiiiiiiiiiiiiii',
    '....ohggbootiiiiittiiiiiiiiiiiii',
    '....ohgbottoiiiiiiiiiiiiiiiiiiii',
    '...ohggbojooiiiiiiiiiitiiiiiiiii',
    '...ohgbojtoiiiiiiiiiiittiiiiiiii',
    '...ohgbojooiiiiiitiiiitttiiiiiii',
    '..ohggbojooiiiiiitttiiitttiiiiii',
    '..ohgbottoiiiiiiiittttiitttiiiii',
    '..ohgbototttiiiiiiitttttittiiiii',
    '.ohggbottoiitttiiiiiittttttiiiii',
    '.ohgbotooiiiiiiiiiiiiiittittiiii',
    '.ohgbojooiiiiiiiiiiiiitttttttiii',
    '.ohgbojooiiiiiiiiiitttttttiiitii',
    '.ohgoojoiibiiiiiiitttttiiiiiiiti',
    '.ohgojjoggbiiiiiiiiiiiiiiiiiiiii',
    '.ohgohhhhgggbiiiiiiiiiiiiiiiiiii',
]

_shade = str.maketrans('hg', 'gb')
_top = [row + row[::-1].translate(_shade) for row in _corner]
_dial = _top + [row.translate(_shade) for row in _top[::-1]]

_metal = {
    '.': None,
    'o': (19, 18, 36),
    's': (99, 130, 157),
    'w': (239, 247, 233),
    'g': (255, 194, 74),
}
PAL_item_bamboo_compass_jade = {**_metal, 'l': (150, 255, 205), 'n': (29, 230, 174), 'd': (0, 164, 161)}
PAL_item_bamboo_compass_red = {**_metal, 'l': (255, 163, 111), 'n': (255, 64, 55), 'd': (186, 22, 55)}

_needle = ['.' * 64] * 6 + [row.center(64, '.') for row in [
    'oo',
    'oo',
    'olno',
    'olno',
    'ollndo',
    'ollndo',
    'ollndo',
    'ollnnddo',
    'ollnnddo',
    'ollnnddo',
    'ollnnndddo',
    'ollnnndddo',
    'ollnnndddo',
    'ollnnnnddddo',
    'ollnnnnddddo',
    'ollnnnnddddo',
    'ollnnnnndddddo',
    'ollnnnnndddddo',
    'ollnnnnndddddo',
    'olllnnnndddddo',
    'olnnnoooondddo',
    'olnoowwggoondo',
    'ooowwwgggooo',
    'oowwwgggggoo',
    'owwwggggggso',
    'owwgggggggso',
    'owgggggggsso',
    'ogggggggssso',
    'ooggggggssoo',
    'ooggggssoo',
    'oooggssooo',
    'owsoooosso',
    'owwwssssso',
    'owwwssso',
    'owwwssso',
    'owwwssso',
    'owwsso',
    'owwsso',
    'owwsso',
    'owwsso',
    'owso',
    'owso',
    'owso',
    'oo',
]] + ['.' * 64] * 14

TEXES = {
    'item/bamboo_compass_dial': _dial,
    'item/bamboo_compass_jade': _needle,
    'item/bamboo_compass_red': _needle,
}
