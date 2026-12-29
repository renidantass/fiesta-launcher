"""Render data for São Paulo. OSM via Geofabrik, IBGE UF 35."""
import osmium as osm, shapely as sh, json, struct, math, zlib, collections, time
from pathlib import Path
sp=sh.geometry.shape(json.load(open('sp.json'))['features'][0]['geometry'])
area=sp.buffer(.018)
sh.prepare(area)
S=1<<27
cells=collections.defaultdict(bytearray)
counts=collections.Counter()
def xy(lon,lat):
    return round(S*(lon+180)/360),round(S*(1-math.asinh(math.tan(math.radians(lat)))/math.pi)/2)
def inside(x,y):
    return -53.2<x<-44 and -25.5<y<-19.6 and sh.contains_xy(area,x,y)
def add(z,kind,name,pts):
    # Each cell contains independent, compressed drawing records.
    name=name.encode()[:110]
    step=1<<(27-z)
    for off in range(0,max(len(pts)-1,1),32):
        part=pts[off:off+33]
        left=min(p[0] for p in part)//step;right=max(p[0] for p in part)//step
        top=min(p[1] for p in part)//step;bottom=max(p[1] for p in part)//step
        record=struct.pack('>BBB',kind,len(name),len(part))+name+struct.pack('>'+'ii'*len(part),*(v for pair in part for v in pair))
        for cx in range(left,right+1):
            for cy in range(top,bottom+1):
                cells[(z,cx,cy)].extend(record)
    counts[z,kind]+=1
def simplify(pts,d):
    if len(pts)<3:return pts
    return [(int(x),int(y)) for x,y in sh.LineString(pts).simplify(d,preserve_topology=False).coords]
for poly in sp.geoms:
    for z,d in ((8,230),(11,36),(14,4)):
        add(z,9,'',simplify([xy(*p[:2]) for p in poly.exterior.coords],d))
cities=[]
start=time.time()
fp=osm.FileProcessor('sudeste.osm.pbf',osm.osm.NODE|osm.osm.WAY).with_locations('flex_mem').with_filter(osm.filter.KeyFilter('place','highway','waterway','natural'))
for obj in fp:
    t=obj.tags
    if obj.is_node():
        kind={'city':10,'town':11,'village':12,'suburb':13,'neighbourhood':14}.get(t.get('place'))
        if not kind or not t.get('name') or not inside(obj.lon,obj.lat):continue
        n=t['name'];pt=xy(obj.lon,obj.lat)
        if kind<=12 and sh.contains_xy(sp,obj.lon,obj.lat):cities.append((n,pt))
        for z in [8,11,14]:
            if z==8 and kind>11 or z==11 and kind>13:continue
            add(z,kind,n,[pt])
        continue
    road=t.get('highway','').split('_link')[0]
    k={'motorway':1,'trunk':1,'primary':2,'secondary':3,'tertiary':4,'residential':5,'unclassified':5,'living_street':5,'service':6,'track':6,'pedestrian':6}.get(road)
    if not k:
        if t.get('waterway')=='river' or t.get('natural')=='coastline':k=7
        else:continue
    nodes=obj.nodes
    if len(nodes)<2 or not nodes[0].location.valid():continue
    first=nodes[0].location
    if not inside(first.lon,first.lat):
        if not nodes[-1].location.valid() or not inside(nodes[-1].lon,nodes[-1].lat):continue
    pts=[xy(p.lon,p.lat) for p in nodes if p.location.valid()]
    if len(pts)<2:continue
    name=t.get('name','')
    ref=t.get('ref','')
    if k<=2 and ref:name=ref.split(';')[0]
    add(14,k,name,pts)
    if k<=4 or k==7:add(11,k,name,simplify(pts,16))
    if k<=2 or k==7:add(8,k,name,simplify(pts,180))
    if counts[14,k]%100000==0:print(k,counts[14,k],round(time.time()-start),flush=True)
print(counts,len(cities),flush=True)
assert len(cities)>500 and counts[14,5]>50000
with open('sp.bin.tmp','wb') as f:
    f.write(struct.pack('>ii',0x53503031,len(cells)))
    f.seek(8+16*len(cells))
    index=[]
    for (z,x,y),rows in sorted(cells.items()):
        blob=zlib.compress(rows,4)
        index.append(struct.pack('>iiii',z<<27 | x<<14 | y,f.tell(),len(blob),len(rows)))
        f.write(blob)
    f.seek(8);f.write(b''.join(index))
Path('sp.bin.tmp').replace('sp.bin')
with open('cidades.tsv','w') as f:
    for n,(x,y) in sorted(cities):print(n,x,y,sep='\t',file=f)
print(len(index),Path('sp.bin').stat().st_size,round(time.time()-start))
