"""Assert real UI bounds, independent targets, and visible profile music states on Android."""
import json
import re
import sys
import xml.etree.ElementTree as ET

path, w, h, cmd, *args = sys.argv[1:]
width, height = int(w), int(h)
pkg = "com.beykus.beygram.dev"
root = ET.parse(path).getroot()
nodes = [node for node in root.iter("node") if node.get("package")==pkg]
parents = {child:parent for parent in root.iter() for child in list(parent)}

def labels(n):
    return tuple(n.get(k,"") for k in ("text","content-desc"))

def bbox(n):
    b = tuple(map(int,re.findall(r"\d+",n.get("bounds",""))))
    if len(b)!=4:
        return None
    l,t,r,d=b
    return b if 0<=l<r<=width and 0<=t<d<=height else None

def matching(target, partial=False):
    for n in nodes:
        if bbox(n) is None:
            continue
        if n.get("resource-id")==target or n.get("resource-id","").endswith(":id/"+target):
            yield n
        elif (any(target in v for v in labels(n)) if partial else target in labels(n)):
            yield n

def boxes(target, partial=False):
    return {bbox(n) for n in matching(target, partial)}

def single(target, partial=False):
    found=boxes(target,partial)
    assert len(found)==1,(target,found)
    return found.pop()

def center(b):
    l,t,r,d=b
    return ((l+r)//2,(t+d)//2)

def action(n):
    while n is not None and n.get("clickable")!="true":
        n=parents.get(n)
    return n if n is not None and bbox(n) and n.get("enabled")=="true" else None

if cmd=="point":
    print(*center(single(args[0])))
elif cmd=="top":
    title,max_y=args
    found=[b for b in boxes(title) if center(b)[1] <= int(max_y)]
    assert len(found)==1,(title,"collapsed toolbar target",found,boxes(title))
elif cmd=="contains":
    assert boxes(args[0],True), args
elif cmd=="contains-point":
    rows={bbox(row) for n in matching(args[0],True) if (row:=action(n)) is not None}
    assert len(rows)==1,(args,rows)
    print(*center(rows.pop()))
elif cmd in ("absent","not-contains"):
    assert not any(boxes(x,cmd=="not-contains") for x in args), args
elif cmd=="wanted":
    text,tag=args
    found=list(matching(tag))
    assert len(found)==1 and action(found[0]) is not None,(tag,found)
    assert any(text in labels(n) for n in found[0].iter("node")),(tag,text)
elif cmd=="touch-geometry":
    # The runner has already set 320 dpi; 48dp == 96 actual pixels.
    targets={}
    for tag in args:
        matches=list(matching(tag))
        assert len(matches)==1, (tag, boxes(tag), "expected exactly one visible tagged control")
        n=matches[0]
        b=bbox(n)
        assert action(n) is n, (tag, b, "must have its own enabled click action")
        l,t,r,d=b
        assert r-l>=96 and d-t>=96, (tag, b, "clipped or below 48dp")
        for prior,(pl,pt,pr,pd) in targets.items():
            overlap=min(r,pr)>max(l,pl) and min(d,pd)>max(t,pt)
            assert not overlap, (tag,prior,b,targets[prior],"positive-area overlapping targets")
        targets[tag]=b
    print(f"width={width} height={height} min_dp=48 targets={targets}")
elif cmd=="counts":
    found=[]
    for tag in args:
        nodes_=list(matching(tag))
        assert len(nodes_)==1, (tag, len(nodes_))
        n=nodes_[0]
        assert action(n) is n, (tag, "missing click action")
        assert any("1" in labels(child) for child in n.iter("node")), (tag, "expected synthetic count 1")
        found.append((tag,bbox(n),1))
    print(f"attachment_count_nodes={found}")
elif cmd=="contains-center":
    print(*center(single(args[0],True)))
elif cmd=="bounds-text":
    print(f"text_geometry={single(args[0],True)}")
elif cmd=="music-lines":
    song,performer,cap_title,cap_artist=args
    art=single(performer,True)
    title=single(song,True)
    assert art[0]==title[0] and art[1]>=title[3], (song,performer,title,art)
    height_track=title[3]-title[1]
    height_artist=art[3]-art[1]
    assert height_track<=int(cap_title) and height_artist<=int(cap_artist), (title,art)
    print(f"track_title_px={height_track} artist_px={height_artist} separate_one_line=true")
elif cmd in ("about-hidden","about-button"):
    primary=list(matching("О себе"))
    assert len(primary)==1,("about heading not unique",len(primary))
    row=parents[primary[0]]
    tree=list(row.iter("node"))
    views=[n for n in nodes if n.get("class")=="android.widget.ScrollView" and n.get("scrollable")=="true" and bbox(n) and bbox(n)[2]-bbox(n)[0]>=width*0.9]
    assert len(views)==1,("profile viewport not unique",len(views))
    box=bbox(views[0]); heading=bbox(primary[0])
    def record(n):
        return [n.get("class"),n.get("text"),n.get("content-desc"),n.get("bounds"),n.get("clickable"),n.get("focusable")]
    if cmd=="about-hidden":
        case=args[0]
        expected={"wholly-cropped":(847,927),"partially-cropped":(733,813)}
        low,high=expected[case]
        def disclosure(n):
            return n.get("class")=="android.widget.Button" or any(
                child.get("class")=="android.widget.Button" or any(
                    x in ("Показать ещё","Свернуть") for x in labels(child)
                ) for child in n.iter("node")
            )
        buttons=[n for n in tree if disclosure(n)]
        bad=[record(n) for n in buttons if any(n.get(k)=="true" for k in ("clickable","long-clickable","focusable"))]
        reported=[record(n) for n in buttons]
        ok=not bad and 1050<=box[3]<=1110 and low<=heading[1]<=high
        print(json.dumps({"phase":case,"valid":ok,"viewport":box,"about_title":heading,"actionable":bad,"reported_buttons":reported},ensure_ascii=False))
        if not ok:
            raise SystemExit(2)
    else:
        label=args[0]
        buttons={bbox(target) for n in matching(label) if n in tree and (target:=action(n)) is not None}
        assert len(buttons)==1,(label,buttons)
        b=buttons.pop()
        l,t,r,d=b
        assert r-l>=96 and d-t>=96 and box[0]<=l<r<=box[2] and box[1]<=t<d<=box[3],(label,b,box)
        if len(args)>1 and args[1]=="point":
            print(*center(b))
        else:
            print(f"action={label} bounds={b} viewport={box} full_48dp=true")
elif cmd=="fixed-toolbar":
    title,phase=args
    found=list(matching(title))
    heading=None
    status=None
    back_bounds=None
    body=None
    inside=[]
    breaches=[]
    if len(found)==1:
        n=found[0]
        bb=bbox(n)
        if bb and n.get("content-desc")==title and n.get("text") in (None,"") and (
            n.get("resource-id")=="horizon_fixed_profile_heading" or
            n.get("resource-id","").endswith(":id/horizon_fixed_profile_heading")
        ):
            heading={"bounds":bb,"parent_bounds":bbox(parents.get(n)),"index":n.get("index"),"name":title,"class":n.get("class")}
    fs=list(matching("в сети"))
    if len(fs)==1:
        status=bbox(fs[0])
    fs={bbox(target) for n in matching("Назад") if (target:=action(n)) is not None}
    if len(fs)==1:
        back_bounds=fs.pop()
    bodies=[n for n in nodes if n.get("class")=="android.widget.ScrollView" and n.get("scrollable")=="true" and bbox(n) and bbox(n)[2]-bbox(n)[0]>=width*0.9 and bbox(n)[3]-bbox(n)[1]>=height*0.4]
    if len(bodies)==1:
        body=bbox(bodies[0])
        inside=[n for n in bodies[0].iter("node") if n is not bodies[0] and bbox(n)]
        def actionable(n):
            return any(n.get(attr)=="true" for attr in ("clickable","long-clickable","checkable","focusable"))
        straddlers=[n for n in inside if bbox(n)[1]<body[1] or bbox(n)[3]>body[3]]
        def record(n):
            return (n.get("text"),n.get("content-desc"),n.get("resource-id"),bbox(n),
                    [a for a in ("clickable","long-clickable","checkable","focusable") if n.get(a)=="true"])
        breaches=[record(n) for n in straddlers if actionable(n)]
    else:
        straddlers=[]
        record=lambda n:None
    portraits=[bbox(n) for n in matching("horizon_scroll_portrait")]
    primary={"chat_profile_return","chat_profile_sound","chat_profile_gift"}
    action_bounds={n.get("resource-id","").split(":id/")[-1]:bbox(n) for n in inside
                   if n.get("resource-id","").split(":id/")[-1] in primary}
    def fits(b, container):
        return bool(b and container and container[0]<=b[0]<b[2]<=container[2] and container[1]<=b[1]<b[3]<=container[3])
    hb=heading["bounds"] if heading else None
    valid=bool(hb and body and back_bounds and status and inside and not breaches
        and hb[2]-hb[0]>=96 and hb[3]-hb[1]>=96
        and back_bounds[2]-back_bounds[0]>=96 and back_bounds[3]-back_bounds[1]>=96
        and max(hb[3],back_bounds[3],status[3])<=body[1]
        and fits(status,hb)
        and len(portraits)<=1 and all(fits(b,body) for b in portraits))
    print(json.dumps({"phase":phase,"valid":valid,"heading":heading,"status":status,"back_bounds":back_bounds,"body_bounds":body,"visible_body_nodes":len(inside),"viewport_breaches":breaches,"reported_off_viewport_nonactions":[record(n) for n in straddlers if record(n) not in breaches],"body_action_bounds":action_bounds,"exported_portraits":portraits},ensure_ascii=False))
    if not valid:
        raise SystemExit(2)
elif cmd=="title-anchor":
    title,phase=args
    found=list(matching(title))
    def receipt(n):
        parent=parents.get(n)
        assert parent is not None, n.attrib
        return {"class":n.get("class"),"text":n.get("text"),"description":n.get("content-desc"),
                "bounds":bbox(n),"sibling_index":n.get("index"),"parent":[parent.get("class"),bbox(parent)]}
    nodes_out=[receipt(n) for n in found]
    valid=(
        len(found)==1 and len(nodes_out)==1
        and title in (nodes_out[0]["description"],nodes_out[0]["text"])
        and bool(nodes_out[0]["bounds"]) and center(nodes_out[0]["bounds"])[1]<=260
        and nodes_out[0]["bounds"][2]-nodes_out[0]["bounds"][0]>=96
        and nodes_out[0]["bounds"][3]-nodes_out[0]["bounds"][1]>=96
    )
    print(json.dumps({"phase":phase,"valid":valid,"nodes":nodes_out},ensure_ascii=False))
    if not valid:
        raise SystemExit(2)
elif cmd=="title-audit":
    title,phase,cap=args
    found=list(matching(title))
    rects=sorted(boxes(title))
    description=[{"text":n.get("text"),"description":n.get("content-desc"),"bounds":bbox(n)} for n in found]
    valid=len(found)==1 and len(rects)==1 and (int(cap)==0 or center(rects[0])[1]<=int(cap))
    print(f"phase={phase} unique_accessible_title={valid} node_count={len(found)} title_nodes={description}")
    if not valid:
        raise SystemExit(2)
elif cmd=="aligned-actions":
    case,*tags=args
    found=[single(t) for t in tags]
    assert len(found)==3 and width==720 and height==1560,(case,width,height,found)
    xs=[center(b)[0] for b in found]
    ys=[center(b)[1] for b in found]
    ws=[b[2]-b[0] for b in found]
    assert xs==sorted(xs) and max(ys)-min(ys)<=4 and max(ws)-min(ws)<=2,(case,found)
    print(f"style={case} quick_action_boxes={found} same_row=true")
elif cmd=="sound-state":
    expected=args[0]
    assert expected in ("checked","unchecked")
    found=list(matching("chat_profile_sound"))
    assert len(found)==1 and action(found[0]) is found[0], found
    n=found[0]
    if n.get("checkable")=="true":
        assert (n.get("checked")=="true")== (expected=="checked"),(expected,n.attrib)
        print(f"sound_toggle={expected} exported_checkable=true")
    else:
        print(f"sound_toggle={expected} exported_checkable=false callback_proof_required=true")
elif cmd=="music-glyph-slot":
    title,glyph=args
    metadata=single("profile_music_list")
    title_box=single(title,True)
    # Title begins after 5dp leading padding, the glyph slot and a 9dp gap. Full device density is forced to 320dpi.
    offset=title_box[0]-metadata[0]
    assert abs(offset-2*(5+int(glyph)+9))<=2,(title_box,metadata,offset,glyph)
    print(f"track_title_left={title_box[0]} metadata_left={metadata[0]} glyph_slot_dp={glyph} side_offset_px={offset}")
elif cmd=="geometry":
    kind,back,*attachments=args
    back_y=center(single(back))[1]
    row_box=single("profile_music_play")
    list_box=single("profile_music_list")
    play_y=center(row_box)[1]
    list_y=center(list_box)[1]
    assert kind=="compact" and back_y<min(play_y,list_y), (back_y,play_y,list_y)
    assert row_box[0]>=list_box[2], (row_box,list_box)
    portal_y=[center(single(label))[1] for label in attachments]
    assert max(play_y,list_y) < min(portal_y), (play_y,list_y,portal_y)
    print(f"width={width} height={height} return_y={back_y} play_y={play_y} list_y={list_y} attachment_y={portal_y}")
else:
    raise SystemExit("unknown assertion")
