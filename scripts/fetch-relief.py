#!/usr/bin/env python3
"""Fetch public-domain NOAA ETOPO1 grid in small latitude bands; output compact signed-meter raster."""
import csv,io,struct,urllib.request,urllib.parse,time,pathlib,gzip,hashlib
# 49..61 N, 11 W..3 E, 1 arc minute. ETOPO1 grid-registered coordinates.
lat0,lon0,step,rows,cols=49.,-11.,1/60,721,841
out=pathlib.Path('src/main/resources/relief.bin')
if out.exists(): print('Using cached NOAA relief');raise SystemExit(0)
cached=pathlib.Path('scripts/relief.bin.gz')
if cached.exists():
    raw=gzip.decompress(cached.read_bytes())
    if hashlib.sha256(raw).hexdigest()!='1598a5a426d4fdbcda2bca344c4cf198e6d59bc4b359900a2ea314fe958001b5':
        raise ValueError('Bundled NOAA grid checksum mismatch')
    out.write_bytes(raw)
    print('Restored bundled NOAA ETOPO1 relief:', rows*cols, 'samples')
    raise SystemExit(0)
base='https://upwell.pfeg.noaa.gov/erddap/griddap/etopo180.csv?'
data=[]
for start in range(0,rows,120):
    end=min(rows-1,start+119)
    q=f'altitude[({lat0+start*step:.10f}):1:({lat0+end*step:.10f})][({lon0}):1:(3)]'
    url=base+urllib.parse.quote(q,safe='():,')
    for attempt in range(3):
        try:
            with urllib.request.urlopen(urllib.request.Request(url,headers={'User-Agent':'Britannia1066 relief build'}),timeout=70) as response:
                reader=csv.reader(io.TextIOWrapper(response,encoding='utf-8'));header=next(reader);next(reader)
                chunk=[int(round(float(r[2]))) for r in reader if len(r)==3]
            if len(chunk)!=(end-start+1)*cols:raise ValueError(f'Unexpected grid size {len(chunk)}')
            data.extend(chunk);print('NOAA rows',start,end,flush=True);break
        except Exception as exc:
            print('NOAA fetch attempt:',exc,flush=True)
            if attempt==2:raise
            time.sleep(3)
out.write_bytes(struct.pack('>iiiddd',0x4252454c,rows,cols,lat0,lon0,step)+struct.pack('>'+str(len(data))+'h',*data))
print('Saved',out,len(data),'real altitude samples')
