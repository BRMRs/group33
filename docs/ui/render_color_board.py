"""Render the documentation-only palette board, XML and contrast report from JSON.

Requires Pillow. Does not touch application resources or contact a service.
"""
import argparse
import json
from pathlib import Path
import xml.etree.ElementTree as ET
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent


def luminance(value):
    channels = [int(value[i:i + 2], 16) / 255 for i in (1, 3, 5)]
    linear = [v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4 for v in channels]
    return sum(v * weight for v, weight in zip(linear, (0.2126, 0.7152, 0.0722)))


def contrast(a, b):
    low, high = sorted((luminance(a), luminance(b)))
    return (high + 0.05) / (low + 0.05)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--font', default='C:/Windows/Fonts/msyh.ttc')
    parser.add_argument('--bold-font', default='C:/Windows/Fonts/msyhbd.ttc')
    args = parser.parse_args()
    palette = json.loads((ROOT / 'medkin-colors.json').read_text(encoding='utf-8'))
    colors = palette['colors']
    c = lambda name: colors['group33_' + name]

    resources = ET.Element('resources')
    resources.append(ET.Comment(' Proposal only: approval and shared-resource integration are separate. '))
    for name, value in colors.items():
        ET.SubElement(resources, 'color', name=name).text = value
    ET.indent(resources, space='    ')
    ET.ElementTree(resources).write(ROOT / 'medkin-colors.xml', encoding='utf-8', xml_declaration=True)

    pairs = [('surface', 'action', 4.5), ('text_primary', 'background', 4.5),
             ('text_secondary', 'surface', 4.5), ('text_secondary', 'background', 4.5),
             ('text_primary', 'brand_accent', 4.5), ('action', 'navigation_selected', 4.5),
             ('outline_control', 'surface', 3), ('outline_control', 'background', 3)]
    pairs += [(name, background, 4.5) for name, background in [
        ('error', 'required_field_background'), ('success', 'success_background'),
        ('warning', 'warning_background'), ('due', 'due_background'),
        ('snoozed', 'snoozed_background'), ('scheduled', 'scheduled_background'),
        ('missed', 'missed_background')]]
    report = []
    for foreground, background, minimum in pairs:
        ratio = contrast(c(foreground), c(background))
        report.append(dict(foreground='group33_' + foreground, background='group33_' + background,
                           ratio=round(ratio, 4), required=minimum, passed=ratio >= minimum))
    assert all(row['passed'] for row in report), report
    (ROOT / 'contrast-report.json').write_text(json.dumps(report, indent=2) + '\n', encoding='utf-8', newline='\n')

    image = Image.new('RGB', (1600, 1680), '#FFFCF9')
    draw = ImageDraw.Draw(image)

    def text(x, y, label, size=22, color=None, bold=False, anchor=None):
        font = ImageFont.truetype(args.bold_font if bold else args.font, size)
        draw.text((x, y), label, font=font, fill=color or c('text_primary'), anchor=anchor)

    def box(x, y, w, h, fill, radius=20, outline=None):
        draw.rounded_rectangle((x, y, x + w, y + h), radius=radius, fill=fill, outline=outline, width=2)

    def line(x, y, w):
        draw.line((x, y, x + w, y), fill=c('outline_subtle'), width=2)

    draw.rectangle((64, 56, 114, 62), fill=c('action'))
    text(132, 40, 'MEDKIN  /  COLOR SYSTEM', 22, bold=True)
    box(1266, 36, 270, 48, c('navigation_selected'), 24)
    text(1401, 59, '待审批 · PROPOSAL', 18, c('action'), anchor='mm')
    text(64, 111, '温暖的橙，清楚的照护。', 48, bold=True)
    text(64, 184, '奶油橙底色 / 轻分区 / 深橙操作     ·     2026-12-02  r2', 22, c('text_secondary'))

    swatches = [('action', '主操作'), ('brand_accent', '品牌强调'), ('background', '页面底色'),
                ('surface_card', '分区表面'), ('navigation_selected', '选中背景'),
                ('text_primary', '主要文字'), ('text_secondary', '辅助文字'), ('outline_control', '控件边界')]
    for index, (name, label) in enumerate(swatches):
        x = 64 + index % 4 * 374
        y = 246 + index // 4 * 142
        box(x, y, 350, 62, c(name), 14, c('outline_subtle') if name in ('surface', 'background') else None)
        text(x, y + 75, label, 21, bold=True)
        text(x + 350, y + 76, c(name), 19, c('text_secondary'), anchor='ra')

    text(64, 553, '状态保持语义，不能全部刷成橙色', 24, bold=True)
    states = [('scheduled', 'scheduled_background', '已计划'), ('due', 'due_background', '待服药'),
              ('snoozed', 'snoozed_background', '已延后'), ('success', 'success_background', '已服药'),
              ('missed', 'missed_background', '已错过'), ('warning', 'warning_background', '待确认'),
              ('error', 'required_field_background', '错误')]
    for index, (foreground, background, label) in enumerate(states):
        x = 64 + index * 214
        box(x, 609, 190, 54, c(background), 27)
        text(x + 95, 636, label, 21, c(foreground), anchor='mm')

    text(64, 710, '01  登录 · 品牌与主操作', 25, bold=True)
    text(832, 710, '02  设置 · 表面与信息层级', 25, bold=True)
    box(64, 768, 704, 754, c('background'), 30, c('outline_subtle'))
    box(832, 768, 704, 754, c('background'), 30, c('outline_subtle'))

    # Existing app artwork, used unchanged in a conceptual UI example.
    logo_path = ROOT.parents[1] / 'android-app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.png'
    logo = Image.open(logo_path).convert('RGBA')
    logo.thumbnail((114, 114), Image.Resampling.LANCZOS)
    image.paste(logo, (416 - logo.width // 2, 847), logo)
    text(416, 989, 'MedKin', 44, bold=True, anchor='mt')
    text(416, 1061, '欢迎使用', 23, c('text_secondary'), anchor='mt')
    box(244, 1143, 344, 72, c('action'), 16)
    text(416, 1179, '本机号码一键登录', 25, c('surface'), bold=True, anchor='mm')
    text(416, 1266, '其他登录方式', 22, c('action'), anchor='mm')
    line(252, 1336, 328)
    text(416, 1381, '亮橙作强调，深橙保证白字可读', 18, c('text_secondary'), anchor='mm')

    text(872, 802, '设置', 32, bold=True)
    box(864, 869, 640, 118, c('background'), 0)
    box(886, 894, 68, 68, c('navigation_selected'), 34)
    text(920, 928, '照', 27, c('action'), bold=True, anchor='mm')
    line(864, 991, 640)
    text(976, 884, '账户身份', 17, c('text_secondary'))
    text(976, 919, '照护者 · 示例账户', 24, bold=True)
    box(864, 1011, 640, 114, c('background'), 0)
    line(864, 1129, 640)
    text(888, 1028, '语言', 17, c('text_secondary'))
    text(888, 1064, '简体中文', 24, bold=True)
    text(1468, 1071, '›', 30, c('action'), anchor='mm')
    box(864, 1149, 640, 170, c('background'), 0)
    line(864, 1323, 640)
    text(888, 1171, '当前长者', 17, c('text_secondary'))
    box(888, 1215, 592, 74, c('background'), 12, c('outline_control'))
    text(910, 1234, '示例长者', 23)
    draw.line((1439, 1248, 1448, 1257, 1457, 1248), fill=c('action'), width=3)
    box(864, 1343, 640, 140, c('background'), 0)
    text(888, 1362, '配对状态', 20, bold=True)
    box(888, 1405, 260, 48, c('warning_background'), 24)
    text(1018, 1429, '等待长者同意', 19, c('warning'), anchor='mm')
    text(1478, 1429, '刷新状态', 20, c('action'), anchor='rm')

    line(64, 1564, 1472)
    text(64, 1590, '配色示意，非 App 截图；不增加功能，不代表最终布局。', 21, c('text_secondary'))
    text(1536, 1593, 'HEX / TOKENS IN JSON + XML', 17, c('action'), anchor='ra')
    assets = ROOT / 'assets'
    assets.mkdir(exist_ok=True)
    image.save(assets / 'medkin-color-board.png', optimize=True)
    print(f'Generated palette board, XML and {len(report)} passing contrast checks.')


if __name__ == '__main__':
    main()
