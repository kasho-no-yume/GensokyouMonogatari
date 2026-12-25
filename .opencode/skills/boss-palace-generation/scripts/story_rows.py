# /// script
# requires-python = ">=3.10"
# dependencies = ["openpyxl>=3.1"]
# ///
"""Show matching outline rows with their source sheet, row number and field labels."""
import argparse
from pathlib import Path
import sys

from openpyxl import load_workbook


OUTLINE = Path(__file__).resolve().parents[4] / 'sheet/story_outline.xlsx'


def main():
    # Windows pipe encoding otherwise depends on the launching shell's code page.
    sys.stdout.reconfigure(encoding='utf-8')
    sys.stderr.reconfigure(encoding='utf-8')
    parser = argparse.ArgumentParser(description='按地点、别名、角色或分段 ID 读取剧情大纲（任一词命中即可）')
    parser.add_argument('terms', nargs='+', help='例如：永远亭 迷途竹林')
    args = parser.parse_args()
    terms = [term.strip().casefold() for term in args.terms if term.strip()]
    if not terms:
        parser.error('请提供至少一个非空关键词')
    book = load_workbook(OUTLINE, read_only=True, data_only=True)
    found = False
    try:
        for title in ('阶段总览', '主线剧情分段表'):
            rows = book[title].values
            headers = next(rows)
            for number, row in enumerate(rows, 2):
                fields = [(name, str(value)) for name, value in zip(headers, row) if value is not None]
                if any(term in value.casefold() for _, value in fields for term in terms):
                    found = True
                    print(f'\n【{title} · 第 {number} 行】')
                    for name, value in fields:
                        print(f'{name}：{value}')
    finally:
        book.close()
    if not found:
        raise SystemExit('大纲中未命中，请核对地点别名、人物或分段 ID。')


if __name__ == '__main__':
    main()
