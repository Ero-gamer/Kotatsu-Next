import os, sys, hashlib, shutil, glob
from lib import *
from designs import *

REPO = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', '..'))
RES = f'{REPO}/app/src/main/res'
OUT_SVG = f'{REPO}/design/app-icons'
VARIANTS = ['auto', 'black', 'white', 'clear', 'mono', 'color']
THEME_OF = {'auto': 'light', 'black': 'dark', 'white': 'light', 'clear': 'color', 'mono': None, 'color': 'color'}
HDR = ('<?xml version="1.0" encoding="utf-8"?>\n')

def fit(i, size=66.0):
    x0, y0, x1, y1 = bbox_of(i)
    s = size / max(x1 - x0, y1 - y0)
    return 54 - s * (x0 + x1) / 2, 54 - s * (y0 + y1) / 2, s

def vector(layers, fit_t=None, extra_ns=True):
    body = ''
    if fit_t:
        tx, ty, s = fit_t
        body += f'\t<group android:translateX="{tx:.3f}" android:translateY="{ty:.3f}" android:scaleX="{s:.5f}" android:scaleY="{s:.5f}" android:pivotX="0" android:pivotY="0">\n'
        for l in layers: body += android_layer(l, 2)
        body += '\t</group>\n'
    else:
        for l in layers: body += android_layer(l, 1)
    return (HDR + '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n\txmlns:aapt="http://schemas.android.com/aapt"\n'
            '\tandroid:width="108dp"\n\tandroid:height="108dp"\n\tandroid:viewportWidth="108"\n\tandroid:viewportHeight="108">\n' + body + '</vector>\n')

_BASE = [0]
def svg_doc(bg_layers, fg_layers, fit_t, bgcolor=None):
    _BASE[0] += 1000; idc = [_BASE[0]]; defs = ''; body = ''
    if bgcolor: body += f'<rect width="108" height="108" fill="{bgcolor}"/>'
    for l in bg_layers:
        d, b = svg_defs_and_layer(l, idc); defs += d; body += b
    tx, ty, s = fit_t
    inner = ''
    for l in fg_layers:
        d, b = svg_defs_and_layer(l, idc); defs += d; inner += b
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108" width="432" height="432"><defs>{defs}</defs>{body}<g transform="translate({tx:.3f} {ty:.3f}) scale({s:.5f})">{inner}</g></svg>\n'

def write(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    open(path, 'w', encoding='utf-8').write(text)

def main(write_repo=True, preview=True):
    files = {}      # path -> text
    aliases_day, aliases_night = [], []
    svgs = {}
    manifest = []
    for i in sorted(D):
        d = D[i]; n = f'{i:02d}'; ft = fit(i)
        fgs = {t: d['fg'](t) for t in ('dark', 'light', 'color')}
        xml = {t: vector(fgs[t], ft) for t in fgs}
        files[f'drawable/ic_i{n}_fg_dark.xml'] = xml['dark']
        for t in ('light', 'color'):
            if xml[t] == xml['dark']:
                aliases_day.append((f'ic_i{n}_fg_{t}', f'ic_i{n}_fg_dark'))
            else:
                files[f'drawable/ic_i{n}_fg_{t}.xml'] = xml[t]
        # auto: day=light, night=dark
        aliases_day.append((f'ic_i{n}_fg_auto', f'ic_i{n}_fg_light' if xml['light'] != xml['dark'] else f'ic_i{n}_fg_dark'))
        aliases_night.append((f'ic_i{n}_fg_auto', f'ic_i{n}_fg_dark'))
        mono_d = geom_d(d['mono']())
        files[f'drawable/ic_i{n}_mono.xml'] = vector([L(mono_d, '#ffffff', eo=True)], ft)
        files[f'drawable/ic_i{n}_bg_color.xml'] = vector(d['bg'](), None)
        for v in VARIANTS:
            name = f'ic_i{n}_{v}'
            fgres = {'auto': f'@drawable/ic_i{n}_fg_auto', 'black': f'@drawable/ic_i{n}_fg_dark', 'white': f'@drawable/ic_i{n}_fg_light',
                     'clear': f'@drawable/ic_i{n}_fg_color', 'mono': f'@drawable/ic_i{n}_mono', 'color': f'@drawable/ic_i{n}_fg_color'}[v]
            bgres = {'auto': '@color/ic_bg_auto', 'black': '@color/ic_bg_black', 'white': '@color/ic_bg_white',
                     'clear': '@android:color/transparent', 'mono': '@color/ic_bg_black', 'color': f'@drawable/ic_i{n}_bg_color'}[v]
            files[f'mipmap-anydpi-v26/{name}.xml'] = (HDR + '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
                f'\t<background android:drawable="{bgres}" />\n\t<foreground android:drawable="{fgres}" />\n'
                f'\t<monochrome android:drawable="@drawable/ic_i{n}_mono" />\n</adaptive-icon>\n')
            files[f'mipmap-anydpi/{name}.xml'] = (HDR + '<layer-list xmlns:android="http://schemas.android.com/apk/res/android">\n'
                f'\t<item android:drawable="{bgres}" />\n\t<item android:drawable="{fgres}" />\n</layer-list>\n')
            # svg master
            th = THEME_OF[v]
            if v == 'mono':
                fg_l = [L(mono_d, '#ffffff', eo=True)]; bgc = '#000000'; bgl = []
            else:
                fg_l = fgs[th or 'dark']; bgl = d['bg']() if v == 'color' else []
                bgc = {'auto': '#ffffff', 'black': '#000000', 'white': '#ffffff', 'clear': None, 'color': None}[v]
            svgs[f'{name}.svg'] = svg_doc(bgl, fg_l, ft, bgc)
            if v == 'auto':
                svgs[f'{name}_night.svg'] = svg_doc([], fgs['dark'], ft, '#000000')
        if i == 4:
            for suffix in ('', '_round'):
                files[f'mipmap-anydpi-v26/ic_launcher{suffix}.xml'] = files[f'mipmap-anydpi-v26/ic_i04_color.xml']
                files[f'mipmap-anydpi/ic_launcher{suffix}.xml'] = files[f'mipmap-anydpi/ic_i04_color.xml']
            nm = XF  # nightly: grey glyph on light grey
            files['__nightly_fg'] = vector([L(geom_d(d['mono']()), '#5a5a5a', eo=True)], ft)
    # values
    def drawable_values(items):
        return HDR + '<resources>\n' + ''.join(f'\t<drawable name="{a}">@drawable/{b}</drawable>\n' for a, b in items) + '</resources>\n'
    files['values/ic_icons.xml'] = (HDR + '<resources>\n\t<color name="ic_bg_auto">#FFFFFF</color>\n\t<color name="ic_bg_black">#000000</color>\n\t<color name="ic_bg_white">#FFFFFF</color>\n'
        + ''.join(f'\t<drawable name="{a}">@drawable/{b}</drawable>\n' for a, b in aliases_day) + '</resources>\n')
    files['values-night/ic_icons.xml'] = (HDR + '<resources>\n\t<color name="ic_bg_auto">#000000</color>\n'
        + ''.join(f'\t<drawable name="{a}">@drawable/{b}</drawable>\n' for a, b in aliases_night) + '</resources>\n')
    # manifest
    for i in sorted(D):
        for v in VARIANTS:
            comp = f'I{i:02d}{v.capitalize()}'
            default = (i == 4 and v == 'color')
            ic = '@mipmap/ic_launcher' if default else f'@mipmap/ic_i{i:02d}_{v}'
            ir = '@mipmap/ic_launcher_round' if default else ic
            manifest.append(f'\t\t<activity-alias\n\t\t\tandroid:name="org.koitharu.kotatsu.icon.{comp}"\n\t\t\tandroid:enabled="{"true" if default else "false"}"\n'
                f'\t\t\tandroid:exported="true"\n\t\t\tandroid:icon="{ic}"\n\t\t\tandroid:label="@string/app_name"\n\t\t\tandroid:roundIcon="{ir}"\n'
                f'\t\t\tandroid:targetActivity="org.koitharu.kotatsu.main.ui.MainActivity">\n\t\t\t<intent-filter>\n\t\t\t\t<action android:name="android.intent.action.MAIN" />\n'
                f'\t\t\t\t<category android:name="android.intent.category.LAUNCHER" />\n\t\t\t</intent-filter>\n\t\t</activity-alias>\n')
    return files, svgs, ''.join(manifest)

if __name__ == '__main__':
    # Regenerates the vector drawables, adaptive icons and SVG masters from designs.py.
    # Needs: pip install shapely svgpathtools. The launcher aliases printed with --manifest belong in AndroidManifest.xml.
    files, svgs, man = main()
    nightly = files.pop('__nightly_fg')
    for k, v in files.items(): write(f'{RES}/{k}', v)
    write(f'{REPO}/app/src/nightly/res/drawable/ic_launcher_nightly_fg.xml', nightly)
    for k, v in svgs.items(): write(f'{OUT_SVG}/{k}', v)
    if '--manifest' in sys.argv: print(man)
    print(f'{len(files)} resources, {len(svgs)} svg masters')
