"""将玩家文字的实际 HUD 字形逐字与独立的原版动作栏样本比对。"""
import base64
import hashlib
import time

from gameplay_checks import Game, plain, rectangle
from hud_cases import _after_fade, _capture, _hold, _set_option
from suite import NotRun, Scenario
from visual_profiles import Display, check_viewport


LONG_TITLE = "云栖古城北门向东穿过白石桥抵达临江湖畔观景长廊"
LONG_SUB = ("沿着东门外的石板路向北前行穿过白石桥抵达江岸观景平台请在松林路口查看蓝色指示牌"
            "前往北岸第二站台的旅客请留意接驳船班次水位变化时渡口将改用东侧栈桥"
            "山路积雪时请走照明步道经过旧钟楼沿湖返回游客服务中心领取地图与热茶")
MIXED_TITLE = "星海港WestGate-B2服务站2026"
MIXED_SUB = ("西门WestGate7开放时间06:30至22:15\n"
             "北岸码头请在B区二号站台等候下一班接驳船\n"
             "南桥检票后前往地下层L2服务台领取2026巡游地图")
MISSING = "\u0378"  # 原版缺字样本，使用未分配的码位。
GUARD = "W " + MISSING + " W"
LONG_STATES = ("text.long-chinese-title", "text.long-subtitle-wrap")
MIXED_STATES = ("text.mixed-default-font", "text.mixed-uniform-font", "text.multiline-subtitle")


def _unpack(record):
    import numpy as np
    x0, y0, x1, y1 = record["bounds"]
    size = (x1 - x0) * (y1 - y0)
    data = np.frombuffer(base64.b64decode(record["bits"], validate=True), dtype=np.uint8)
    return np.unpackbits(data, bitorder="little")[:size].reshape(y1-y0, x1-x0).astype(bool)


def _trim(mask):
    import numpy as np
    ys, xs = np.nonzero(mask)
    return mask[min(ys):max(ys)+1, min(xs):max(xs)+1] if len(xs) else mask[:0, :0]


def _match(a, b, radius):
    """按全部墨迹的交并比评分，只给字体栅格取整留出位移余量。"""
    total = int(a.sum()) + int(b.sum())
    best = (0.0, 0, 0)
    if not total:
        return best
    for dy in range(-radius, radius+1):
        for dx in range(-radius, radius+1):
            ay, ax = max(0, dy), max(0, dx)
            by, bx = max(0, -dy), max(0, -dx)
            h, w = min(a.shape[0]-ay, b.shape[0]-by), min(a.shape[1]-ax, b.shape[1]-bx)
            if min(w,h) <= 0:
                continue
            overlap = int((a[ay:ay+h, ax:ax+w] & b[by:by+h, bx:bx+w]).sum())
            score = overlap / (total - overlap)
            if score > best[0]:
                best = (score, dx, dy)
    return best


def compare_letters(text, reference, observed, edges, missing, scale):
    import numpy as np
    radius = 1 if scale <= 3 else 2
    score, dx, dy = _match(reference, observed, radius)
    aligned = np.zeros(reference.shape, dtype=bool)
    ax, ay, bx, by = max(0,dx), max(0,dy), max(0,-dx), max(0,-dy)
    h, w = min(aligned.shape[0]-ay, observed.shape[0]-by), min(aligned.shape[1]-ax, observed.shape[1]-bx)
    if min(h,w) > 0:
        aligned[ay:ay+h,ax:ax+w] = observed[by:by+h,bx:bx+w]
    errors, characters = [], []
    if score < .88:
        errors.append(f"整行笔画与原版字样交并比 {score:.3f}")
    for i, char in enumerate(text):
        if char.isspace():
            continue
        left, right = max(0, edges[i]), min(reference.shape[1], edges[i+1])
        ref, actual = reference[:,left:right], aligned[:,left:right]
        letter_score = _match(ref, actual, radius)[0]
        tofu = bool(ref.any() and missing.size and _match(_trim(ref), missing, 1)[0] >= .97)
        if tofu or not ref.any() or letter_score < .84:
            why = "与原版缺字框相同" if tofu else "原版字样为空" if not ref.any() else f"笔画交并比 {letter_score:.3f}"
            errors.append(f"第 {i+1} 字 {char}（U+{ord(char):04X}）{why}")
        characters.append({"char": char, "score": round(letter_score, 4), "fallback": tofu})
    return {"lineScore": round(score, 4), "characters": characters, "errors": errors}


def check_position(bounds, center, top, width, height, sx, sy, previous_bottom):
    x0,y0,x1,y1 = bounds
    errors = []
    if min(x0,y0,width-x1,height-y1) <= 0:
        errors.append(f"画面边缘裁切 {bounds}")
    if abs((x0+x1)/2-center) > 2.5*sx or abs(y0-top) > 3*sy:
        errors.append(f"中心/顶边实测 {(x0+x1)/2:.1f}/{y0}，预期 {center:.1f}/{top:.1f} 附近")
    if previous_bottom is not None and previous_bottom >= y0:
        errors.append("两行重叠或没有间隔")
    return errors


def _review(view, lines, masks, evidence, guard_offsets):
    import numpy as np
    width,height = view["framebufferWidth"], view["framebufferHeight"]
    gw,gh = view["width"], view["height"]
    sx,sy = width/gw, height/gh
    center = (gw//2)*sx
    matches = masks["references"]
    errors = []
    if len(matches[-1]) != 1 or len(matches[-2]) > 1:
        raise AssertionError("无法从原版动作栏分离缺字参考和左右定位字")
    guard_record = matches[-1][0]
    guard_mask = _unpack(guard_record)
    origin = (gw//2 - guard_offsets[-1]//2)*sx - guard_record["bounds"][0]
    left, right = (round(origin + n*sx) for n in guard_offsets[2:4])
    if not guard_mask[:, :left].any() or not guard_mask[:, right:].any():
        raise AssertionError("缺字采样缺少左右两个可见的定位字")
    if matches[-2]:
        missing = _unpack(matches[-2][0])
        evidence["missingGlyphBounds"] = matches[-2][0]["bounds"]
    else:
        # 经典字体可能把未知码位画成空白，用同帧两个可见定位字确认空白属于该槽位。
        missing = guard_mask[:, left:right]
        if missing.any():
            raise AssertionError("独立缺字参考为空，但定位字之间仍存在笔画")
        evidence["missingGlyphBounds"] = None
    evidence["missingGlyphGuardBounds"] = guard_record["bounds"]
    if len(masks["title"]) != 1 or len(masks["subtitle"]) != len(lines)-1:
        errors.append(f"主标题/副字幕形数 {len(masks['title'])}/{len(masks['subtitle'])}，预期 1/{len(lines)-1}")
    observed = [masks["title"][0] if masks["title"] else None, *masks["subtitle"]]
    data, previous_bottom = [], None
    for i,(line,refs) in enumerate(zip(lines,matches[:-2], strict=True)):
        if len(refs) != 1 or i >= len(observed) or observed[i] is None:
            errors.append(f"第 {i+1} 行缺少实际画面或唯一的原版字样参考")
            continue
        ref, target = refs[0], observed[i]
        bounds = target["bounds"]
        ref_mask, actual_mask = _unpack(ref), _unpack(target)
        prefix = line["offsets"]
        # 槽位由原版字体量出的逐前缀宽度决定，截图取整只在笔画比较时容许一个物理像素。
        origin = (gw//2 - prefix[-1]//2)*sx
        edges = [round(origin + n*sx - ref["bounds"][0]) for n in prefix]
        edges[0],edges[-1] = 0, ref_mask.shape[1]
        checked = compare_letters(line["text"], ref_mask, actual_mask, edges, missing, view["guiScale"])
        y = gh//4 if i == 0 else gh//4 + view["fontHeight"]+4 + (i-1)*(view["fontHeight"]+2)
        checked["errors"].extend(check_position(bounds,center,y*sy,width,height,sx,sy,previous_bottom))
        checked.update(text=line["text"], bounds=bounds, referenceBounds=ref["bounds"])
        errors.extend(f"第 {i+1} 行：{msg}" for msg in checked["errors"])
        previous_bottom = bounds[3]
        data.append(checked)
    evidence.update(lines=data, actualTitleBounds=[a["bounds"] for a in masks["title"]],
                    actualSubtitleBounds=[a["bounds"] for a in masks["subtitle"]], errors=errors)
    if errors:
        raise AssertionError(" / ".join(errors[:6]))
    title_ref = _unpack(matches[0][0])
    return hashlib.sha256(str(title_ref.shape).encode() + np.packbits(title_ref).tobytes()).hexdigest()


def _font(ctx, enabled=None):
    fields = {} if enabled is None else {"enabled": enabled}
    result = ctx.call("hud", action="text-uniform", **fields)
    if enabled is not None:
        ctx.wait(lambda: ctx.call("hud", action="text-uniform") is enabled, "等待原版字体选项生效")
    return result


def _stage(ctx, game, title, subtitle, x, uniform, stage):
    _font(ctx, uniform)
    game.close()
    game.place(x-3.5, 16.5)
    game.call("look", yaw=0.0, pitch=85.0)
    clear_by = time.monotonic()+4.4
    game.wait(lambda: time.monotonic()>=clear_by, "等待字体资源重载以及上一段标题结束", timeout=12)
    view = ctx.call("ui", action="viewport")
    view["fontHeight"] = ctx.call("hud", action="font")["fontHeight"]
    evidence = ctx.visual_evidence["fonts"][stage] = {"uniform": uniform, "viewport":view}
    initial = ctx.viewport
    # 原版启用 Unicode 字体时会把奇数 GUI 比例调整为偶数，记录并验证此次切换的实际视口。
    allowed_scale = 0 if uniform else initial["guiScale"]
    problem = check_viewport(Display(initial["windowWidth"], initial["windowHeight"], allowed_scale), view)
    if problem:
        raise NotRun(problem)
    lines = ctx.call("hud", action="text-lines", title=title, subtitle=subtitle, guiWidth=view["width"])
    if len(lines) < 3:
        raise NotRun(f"此窗口内副字幕只产生 {len(lines)-1} 行，未形成多行测试条件")
    stored = game.area(title)
    assert stored and stored["name"] == title and stored["subtitle"] == subtitle, "正式域名文件没有保留预期的玩家文字"
    evidence["source"] = {"name": stored["name"], "subtitle":stored["subtitle"]}
    game.place(x+3.5, 16.5)
    _hold(game, "opengl", title)
    game.call("hud", action="clear-chat")
    first = _capture(ctx, "text-"+stage+"-hold1")
    game.ticks(3)
    second = _capture(ctx, "text-"+stage+"-hold2")
    frames = [first, second, *_after_fade(game, "text-"+stage)]
    refs = []
    guard_offsets = ctx.call("hud", action="text-lines", title=GUARD, subtitle="", guiWidth=view["width"])[0]["offsets"]
    for index, text in enumerate([line["text"] for line in lines]+[MISSING, GUARD]):
        ctx.call("hud", action="text-reference", text=text)
        game.ticks(3)
        refs.append(_capture(ctx, f"text-{stage}-ref{index}"))
    ctx.call("hud", action="text-reference", text="")
    masks = ctx.call("hud", action="text-ink", frames=frames, references=refs, scale=round(view["guiScale"]))
    evidence.update(active=[first+".png", second+".png"], faded=[f+".png" for f in frames[2:]],
                    referenceScreenshots=[f+".png" for f in refs], expectedLines=[line["text"] for line in lines])
    evidence["fontAppearance"] = _review(view, lines, masks, evidence, guard_offsets)
    evidence["glyphOffsets"] = lines[0]["offsets"]
    return [first+".png",second+".png"], lines[0]["offsets"]


def _run(ctx, mixed):
    game = Game(ctx)
    game.close()
    previous_font = _font(ctx)
    config = game.config()
    settings = [("hintrender","hintRender","OpenGL",config.get("hintRender","OpenGL")),
                ("titlestyle","titleStyle","simple",config.get("titleStyle","mixed")),
                ("titlesize","titleSize","small",config.get("titleSize","medium")),
                ("replacesubtitlesize","subtitlesize","small",config.get("subtitlesize","auto"))]
    title, subtitle, x = (MIXED_TITLE,MIXED_SUB,216) if mixed else (LONG_TITLE,LONG_SUB,200)
    evidence = ctx.visual_evidence = {"checks":[], "screenshots":[], "fonts":{}}
    try:
        for command,key,value,_ in settings:
            _set_option(game,command,key,value)
        game.close()
        game.add(rectangle(title,x,12,8,surfacename=None,color="#55FFFF",subtitle=subtitle,subtitlecolor="#FF55FF"))
        shots, default = _stage(ctx,game,title,subtitle,x,False,"mixed-default" if mixed else "long-chinese")
        evidence["checks"].extend(["正式文件玩家原文","原版逐字图样与缺字负控","完整行数与位置","淡出前后实像素"])
        if not mixed:
            ctx.record_player_state(LONG_STATES[0],shots[0])
            ctx.record_player_state(LONG_STATES[1],shots[1])
            return "长中文主标题与自动换行副字幕均经逐字画面对照"
        ctx.record_player_state(MIXED_STATES[0], shots[0])
        ctx.record_player_state(MIXED_STATES[2], shots[1])
        uniform_shots, changed = _stage(ctx,game,title,subtitle,x,True,"mixed-uniform")
        assert default != changed, "切换原版字体后混排字符的逻辑字宽均未改变，无法独立证明字形切换"
        evidence["checks"].append("Unicode 字体切换后实际字形改变")
        ctx.record_player_state(MIXED_STATES[1], uniform_shots[0], viewport=evidence["fonts"]["mixed-uniform"]["viewport"])
        return "同一组中英数字和手动换行文字在两种游戏字体均与原版逐字一致"
    finally:
        try:
            ctx.call("hud", action="text-reference", text="")
            _font(ctx,previous_font)
        finally:
            for command,key,_,old in reversed(settings):
                _set_option(game,command,key,old)
            game.close()


def scenarios(target):
    return (Scenario("hud.text.long-chinese", "长中文域名与较长副字幕自动换行", lambda c: _run(c,False),
                     visual=True, player_states=LONG_STATES),
            Scenario("hud.text.mixed-fonts", "中英数字混排、明确换行及原版字体切换", lambda c: _run(c,True),
                     visual=True, player_states=MIXED_STATES))
