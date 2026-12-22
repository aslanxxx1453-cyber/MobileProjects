import cairosvg
S={ # stroke icons, 24x24
'back':'M19,12 L5,12 M11,6 L5,12 L11,18','forward':'M5,12 L19,12 M13,6 L19,12 L13,18','up':'M12,19 L12,5 M6,11 L12,5 L18,11',
'refresh':'M19,12 A7,7 0 1 1 16.5,6.6 M17,3 L17,7 L13,7','menu':'M4,7 L20,7 M4,12 L20,12 M4,17 L20,17',
'search':'M16,10.5 A5.5,5.5 0 1 1 5,10.5 A5.5,5.5 0 1 1 16,10.5 M14.5,14.5 L20,20','close':'M7,7 L17,17 M17,7 L7,17',
'plus':'M12,5 L12,19 M5,12 L19,12',
'cut':'M9,17 A2.5,2.5 0 1 1 4,17 A2.5,2.5 0 1 1 9,17 M20,17 A2.5,2.5 0 1 1 15,17 A2.5,2.5 0 1 1 20,17 M8,15 L16,4 M16,15 L8,4',
'copy':'M9,8 L19,8 L19,20 L9,20 Z M15,8 L15,4 L5,4 L5,16 L9,16','paste':'M8,5 L5,5 L5,20 L19,20 L19,5 L16,5 M9,3.5 L15,3.5 L15,7 L9,7 Z M9,12 L15,12 M9,16 L13,16',
'rename':'M4,20 L5,16 L16,5 L19,8 L8,19 Z M14,7 L17,10','share':'M12,15 L12,4 M8,8 L12,4 L16,8 M6,12 L6,20 L18,20 L18,12',
'delete':'M5,7 L19,7 M9,7 L9,4 L15,4 L15,7 M7,7 L8,20 L16,20 L17,7 M10.5,11 L10.5,16 M13.5,11 L13.5,16',
'sort':'M8,5 L8,19 M5,16 L8,19 L11,16 M16,19 L16,5 M13,8 L16,5 L19,8','grid':'M4,4 L10,4 L10,10 L4,10 Z M14,4 L20,4 L20,10 L14,10 Z M4,14 L10,14 L10,20 L4,20 Z M14,14 L20,14 L20,20 L14,20 Z',
'list':'M4,6 L5,6 M9,6 L20,6 M4,12 L5,12 M9,12 L20,12 M4,18 L5,18 M9,18 L20,18','more':'M5,12 L5.1,12 M12,12 L12.1,12 M19,12 L19.1,12',
'pc':'M3,5 L21,5 L21,16 L3,16 Z M12,16 L12,20 M8,20 L16,20','drive':'M4,13 L6.5,5 L17.5,5 L20,13 L20,19 L4,19 Z M4,13 L20,13 M16,16 L16.1,16',
'sd':'M7,3 L15,3 L18,6 L18,21 L6,21 L6,4 Z M9,6 L9,9 M12,6 L12,9 M15,7 L15,9','download':'M12,4 L12,15 M7,10 L12,15 L17,10 M5,20 L19,20',
'doc':'M6,3 L14,3 L18,7 L18,21 L6,21 Z M9,11 L15,11 M9,15 L15,15','image':'M4,5 L20,5 L20,19 L4,19 Z M4,17 L9,11 L13,16 L15,13.5 L20,18 M15.5,9 L15.6,9',
'music':'M9,18 L9,6 L18,4 L18,16 M9,18 A2.5,2.5 0 1 1 4,18 A2.5,2.5 0 1 1 9,18 M18,16 A2.5,2.5 0 1 1 13,16 A2.5,2.5 0 1 1 18,16',
'video':'M3,6 L15,6 L15,18 L3,18 Z M15,11 L21,7 L21,17 L15,13','camera':'M4,7 L8,7 L9.5,5 L14.5,5 L16,7 L20,7 L20,19 L4,19 Z M15,13 A3,3 0 1 1 9,13 A3,3 0 1 1 15,13',
'pin':'M12,3 L14.6,9 L21,9.6 L16.2,13.9 L17.6,20.2 L12,16.9 L6.4,20.2 L7.8,13.9 L3,9.6 L9.4,9 Z','restore':'M4,8 L15,8 A5,5 0 0 1 15,18 L8,18 M8,4 L4,8 L8,12',
'settings':'M4,7 L13,7 M18,7 L20,7 M18,7 A2.3,2.3 0 1 1 13.4,7 A2.3,2.3 0 1 1 18,7 M4,16 L6,16 M11,16 L20,16 M11,16 A2.3,2.3 0 1 1 6.4,16 A2.3,2.3 0 1 1 11,16',
'eye':'M2.5,12 C6,6 18,6 21.5,12 C18,18 6,18 2.5,12 Z M14.5,12 A2.5,2.5 0 1 1 9.5,12 A2.5,2.5 0 1 1 14.5,12',
'moon':'M19,14.5 A8,8 0 1 1 9.5,5 A6.5,6.5 0 0 0 19,14.5 Z','save':'M4,4 L16,4 L20,8 L20,20 L4,20 Z M8,4 L8,9 L14,9 L14,4 M7,20 L7,13 L17,13 L17,20',
'outline':'M3,5 L9,5 L11,8 L21,8 L21,19 L3,19 Z','check':'M5,12.5 L10,17.5 L19,7',
'clock':'M20,12 A8,8 0 1 1 4,12 A8,8 0 1 1 20,12 M12,7.5 L12,12 L15,14',
'home':'M4,11 L12,4 L20,11 M6,9.5 L6,20 L18,20 L18,9.5 M10,20 L10,14 L14,14 L14,20',
'undo':'M5,9 L14,9 A5,5 0 0 1 14,19 L9,19 M9,5 L5,9 L9,13',
'info':'M20,12 A8,8 0 1 1 4,12 A8,8 0 1 1 20,12 M12,11 L12,16 M12,8 L12.1,8',
'zip':'M6,3 L18,3 L18,21 L6,21 Z M12,3 L12,5 M12,7 L12,9 M12,11 L12,13 M10.5,15 L13.5,15 L13.5,18 L10.5,18 Z',
'tab':'M3,5 L10,5 L12,8 L21,8 L21,19 L3,19 Z M3,11 L21,11',
'cmd':'M4,6 L10,12 L4,18 M12,18 L20,18',
'color':'M12,3 C16,8 18,11 18,14.5 A6,6 0 0 1 6,14.5 C6,11 8,8 12,3 Z',
'open':'M10,5 L5,5 L5,19 L19,19 L19,14 M13,4 L20,4 L20,11 M20,4 L11,13',
'all':'M3,12 L7.5,16.5 L15,8 M12,15 L13.5,16.5 L21,8',
'newdir':'M3,5 L9,5 L11,8 L21,8 L21,19 L3,19 Z M12,11 L12,16 M9.5,13.5 L14.5,13.5',
'minus':'M5,12 L19,12',
'cloud':'M7,18 A4,4 0 0 1 7,10 A5.5,5.5 0 0 1 17.5,10.5 A3.8,3.8 0 0 1 17,18 Z'}
V='<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="%ddp" android:height="%ddp" android:viewportWidth="%d" android:viewportHeight="%d">%s</vector>'
for n,p in S.items():
    w='3' if n=='more' else '1.7'
    open(f'res/drawable/ic_{n}.xml','w').write(V%(24,24,24,24,f'<path android:pathData="{p}" android:strokeColor="#FF000000" android:strokeWidth="{w}" android:strokeLineCap="round" android:strokeLineJoin="round"/>'))
F=[('#E5A100','M4,10 L4,38 A2,2 0 0 0 6,40 L42,40 A2,2 0 0 0 44,38 L44,14 A2,2 0 0 0 42,12 L24,12 L20,8 L6,8 A2,2 0 0 0 4,10 Z'),('#FFCA45','M4,17 L44,17 L44,38 A2,2 0 0 1 42,40 L6,40 A2,2 0 0 1 4,38 Z')]
vp=lambda L:''.join(f'<path android:pathData="{p}" android:fillColor="{c}"/>' for c,p in L)
open('res/drawable/folder.xml','w').write(V%(48,48,48,48,vp(F)))
# launcher, 108 grid: open folder with two panes
L=[('#FFB300','M28,38 A3,3 0 0 1 31,35 L47,35 L53,41 L77,41 A3,3 0 0 1 80,44 L80,52 L28,52 Z'),('#FFFFFF','M34,44 L74,44 L74,64 L34,64 Z'),('#90B8E8','M38,48 L50,48 L50,50.5 L38,50.5 Z M55,48 L70,48 L70,50.5 L55,50.5 Z'),('#FFD54F','M28,54 L80,54 L80,72 A3,3 0 0 1 77,75 L31,75 A3,3 0 0 1 28,72 Z')]
open('res/drawable/ic_fg.xml','w').write(V%(108,108,108,108,vp(L)))
open('res/mipmap-anydpi-v26/ic_launcher.xml','w').write('<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android"><background android:drawable="@color/ic_bg"/><foreground android:drawable="@drawable/ic_fg"/></adaptive-icon>')
sp=lambda L:''.join(f'<path d="{p}" fill="{c}"/>' for c,p in L)
svg=f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="18 18 72 72"><rect x="20" y="20" width="68" height="68" rx="15" fill="#1565C0"/>{sp(L)}</svg>'
for d,s in(('xhdpi',96),('xxxhdpi',192)): cairosvg.svg2png(svg.encode(),write_to=f'res/mipmap-{d}/ic_launcher.png',output_width=s,output_height=s)
o=f'<svg xmlns="http://www.w3.org/2000/svg" width="1000" height="560" viewBox="0 0 500 280"><rect width="500" height="280" fill="#fff"/>'
for i,(n,p) in enumerate(S.items()):
    o+=f'<g transform="translate({10+(i%10)*48},{8+i//10*50})"><path d="{p}" fill="none" stroke="#223" stroke-width="{3 if n=="more" else 1.7}" stroke-linecap="round" stroke-linejoin="round"/><text y="34" font-size="7">{n}</text></g>'
o+=f'<g transform="translate(300,210)">{sp(F)}</g><svg x="380" y="205" width="64" height="64" viewBox="18 18 72 72"><rect x="20" y="20" width="68" height="68" rx="15" fill="#1565C0"/>{sp(L)}</svg></svg>'
cairosvg.svg2png(o.encode(),write_to='build/icons.png')
