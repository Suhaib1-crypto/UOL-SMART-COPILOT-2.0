package pk.uolcopilot

/** Animated background scenes drawn as soft SVG silhouettes. */
object Fx {
    const val CSS = """
.f{position:absolute;animation-iteration-count:infinite;animation-timing-function:linear;will-change:transform}
.fall{animation-name:fall}.rise{animation-name:rise}.fly{animation-name:fly}.slide{animation-name:slide;animation-timing-function:ease-in-out;animation-direction:alternate}
.drift{animation-name:drift;animation-timing-function:ease-in-out}.pulse{animation-name:pulse;animation-timing-function:ease-in-out}
.twinkle{animation-name:twinkle;animation-timing-function:ease-in-out}.sway{animation-name:sway;animation-timing-function:ease-in-out;transform-origin:50% 100%}
.wavemove{animation-name:wavemove}.shoot{animation-name:shoot}
.win{animation:twinkle 5s ease-in-out infinite}.flap{animation:flap .5s ease-in-out infinite alternate;transform-origin:12px 12px}
@keyframes fall{from{transform:translateY(-12vh) rotate(0)}to{transform:translateY(112vh) rotate(360deg)}}
@keyframes rise{from{transform:translateY(112vh)}to{transform:translateY(-12vh) translateX(24px)}}
@keyframes fly{from{transform:translateX(-20vw)}50%{transform:translateX(50vw) translateY(-14px)}to{transform:translateX(120vw)}}
@keyframes slide{from{transform:translateX(-14px)}to{transform:translateX(14px)}}
@keyframes drift{0%,100%{transform:translate(0,0)}25%{transform:translate(30px,-20px)}50%{transform:translate(-10px,-40px)}75%{transform:translate(-30px,-15px)}}
@keyframes pulse{0%,100%{transform:scale(1);opacity:.7}50%{transform:scale(1.12);opacity:1}}
@keyframes twinkle{0%,100%{opacity:.1}50%{opacity:.9}}
@keyframes sway{0%,100%{transform:rotate(-3deg)}50%{transform:rotate(3deg)}}
@keyframes wavemove{from{transform:translateX(0)}to{transform:translateX(-50%)}}
@keyframes shoot{0%{transform:rotate(25deg) translate(-120px,-60px);opacity:0}10%{opacity:1}40%,100%{transform:rotate(25deg) translate(520px,240px);opacity:0}}
@keyframes flap{from{transform:scaleX(1)}to{transform:scaleX(.35)}}
"""
    private const val BIRD = "<path d='M0 6Q6 0 12 6Q18 0 24 6Q18 4 12 9Q6 4 0 6Z'/>"
    private const val PETAL = "<path d='M8 0C14 4 14 12 8 18C2 12 2 4 8 0Z'/>"
    private const val STAR = "<path d='M8 0L10 6L16 8L10 10L8 16L6 10L0 8L6 6Z'/>"
    private const val CLOUD = "<ellipse cx='20' cy='20' rx='18' ry='9'/><ellipse cx='36' cy='14' rx='14' ry='12'/><ellipse cx='50' cy='21' rx='12' ry='8'/>"
    private const val FISH = "<path d='M0 8Q10 0 20 8Q10 16 0 8ZM20 8L28 2L28 14Z'/>"
    private const val PINE = "<path d='M16 0L30 22H22L32 38H0L10 22H2Z'/><rect x='14' y='38' width='4' height='8'/>"
    private const val PLANET = "<circle cx='20' cy='20' r='10'/><ellipse cx='20' cy='20' rx='19' ry='5' fill='none' stroke='currentColor' stroke-width='2' transform='rotate(-20 20 20)'/>"
    private const val BFLY = "<g class='flap'><ellipse cx='7' cy='8' rx='6' ry='7'/><ellipse cx='17' cy='8' rx='6' ry='7'/><ellipse cx='8' cy='17' rx='4' ry='5'/><ellipse cx='16' cy='17' rx='4' ry='5'/></g><rect x='11.5' y='4' width='1' height='16'/>"

    private fun sp(cls: String, pos: String, w: Int, dur: Int, delay: Int, vb: String, inner: String, color: String, op: Double = 0.6) =
        "<svg class='f $cls' viewBox='$vb' fill='currentColor' style='$pos;width:${w}px;color:$color;opacity:$op;animation-duration:${dur}s;animation-delay:-${delay}s'>$inner</svg>"
    private fun at(x: Int, y: Int) = "left:$x%;top:$y%"
    private fun ground(x: Int) = "left:$x%;bottom:66px"
    private fun glow(c: String, x: Int, y: Int) =
        "<div class='f pulse' style='left:$x%;top:$y%;width:240px;height:240px;margin:-120px;border-radius:50%;background:radial-gradient(circle,${c}55,transparent 65%);animation-duration:7s'></div>"
    private fun mount(c: String, op: Double, h: Int, d: String) =
        "<svg class='f slide' viewBox='0 0 400 120' preserveAspectRatio='none' fill='currentColor' style='left:-5%;bottom:60px;width:110%;height:${h}px;color:$c;opacity:$op;animation-duration:30s'><path d='$d'/></svg>"
    private fun wave(c: String, op: Double, b: Int, h: Int, dur: Int) =
        "<svg class='f wavemove' viewBox='0 0 800 60' preserveAspectRatio='none' fill='currentColor' style='left:0;bottom:${b}px;width:200%;height:${h}px;color:$c;opacity:$op;animation-duration:${dur}s'><path d='M0 20Q50 0 100 20T200 20T300 20T400 20T500 20T600 20T700 20T800 20V60H0Z'/></svg>"
    private fun stars(n: Int, c: String) = (0 until n).joinToString("") { i ->
        sp("twinkle", at((i * 53) % 96, (i * 29) % 60), 8 + (i % 3) * 4, 3 + i % 4, i, "0 0 16 16", STAR, c, 0.8) }
    private fun petals(n: Int, c1: String, c2: String) = (0 until n).joinToString("") { i ->
        sp("fall", "left:${(i * 37) % 95}%;top:0", 12 + (i % 3) * 5, 12 + (i % 5) * 3, i * 3, "0 0 16 18", PETAL, if (i % 2 == 0) c1 else c2, 0.6) }
    private fun birds(c: String, vararg ys: Int) = ys.mapIndexed { i, y -> sp("fly", at(0, y), 26 - i * 3, 28 + i * 8, 4 + i * 11, "0 0 24 12", BIRD, c, 0.5) }.joinToString("")
    private fun clouds(c: String, op: Double, vararg ys: Int) = ys.mapIndexed { i, y -> sp("fly", at(0, y), 64 + i * 10, 80 + i * 15, 10 + i * 30, "0 0 64 30", CLOUD, c, op) }.joinToString("")
    private fun flowers(cols: List<String>) = cols.mapIndexed { i, c ->
        sp("sway", ground(4 + i * (88 / cols.size)), 26, 4 + i % 3, i, "0 0 24 40", "<rect x='11' y='14' width='2' height='26' rx='1'/><circle cx='12' cy='6' r='4.5'/><circle cx='6' cy='11' r='4.5'/><circle cx='18' cy='11' r='4.5'/><circle cx='8' cy='3' r='4'/><circle cx='16' cy='3' r='4'/><circle cx='12' cy='8' r='3' fill='#FFD966'/>", c, 0.75) }.joinToString("")
    private fun butterflies(vararg c: String) = c.mapIndexed { i, col ->
        sp("drift", at(15 + i * 30, 30 + i * 18), 24, 9 + i * 2, i * 3, "0 0 24 24", BFLY, col, 0.75) }.joinToString("")

    fun scene(id: String, a1: String, a2: String, fg: String): String = when (id) {
        "dawn" -> glow(a1, 50, 88) + mount(a2, 0.28, 150, "M0 120L0 70L60 20L110 60L170 10L240 70L300 30L360 65L400 40L400 120Z") +
            mount(a1, 0.22, 110, "M0 120L0 80L80 40L150 75L220 30L300 80L400 50L400 120Z") + birds(fg, 14, 24, 34) + clouds(fg, 0.12, 10, 30)
        "city" -> stars(8, fg) + clouds(fg, 0.08, 14, 30) +
            "<svg class='f' viewBox='0 0 400 80' preserveAspectRatio='none' fill='currentColor' style='left:0;bottom:66px;width:100%;height:90px;color:$a2;opacity:.35'>" +
            (0 until 14).joinToString("") { i -> val h = 20 + (i * 37) % 45; "<rect x='${i * 29}' y='${80 - h}' width='25' height='$h'/>" } +
            (0 until 18).joinToString("") { i -> "<rect class='win' style='animation-delay:-${i % 5}s' x='${6 + (i * 23) % 380}' y='${40 + (i * 11) % 36}' width='3' height='3' fill='$a1'/>" } + "</svg>" +
            "<span class='f fly' style='left:0;top:12%;width:4px;height:4px;border-radius:50%;background:$a1;box-shadow:0 0 8px $a1;animation-duration:30s'></span>"
        "ocean" -> wave(a1, 0.18, 150, 70, 16) + wave(a2, 0.15, 110, 60, 10) + wave(a1, 0.22, 70, 50, 22) +
            (0 until 4).joinToString("") { i -> sp("fly", at(0, 22 + i * 16), 26 + i * 3, 30 + i * 8, i * 11, "0 0 28 16", FISH, fg, 0.35) } +
            (0 until 6).joinToString("") { i -> sp("rise", "left:${8 + i * 15}%;top:0", 10 + i % 3 * 4, 10 + i * 2, i * 3, "0 0 10 10", "<circle cx='5' cy='5' r='4' fill='none' stroke='currentColor'/>", fg, 0.5) }
        "space" -> stars(16, fg) + sp("pulse", at(76, 10), 70, 9, 0, "0 0 40 40", PLANET, a1, 0.55) +
            "<span class='f shoot' style='left:10%;top:15%;width:90px;height:2px;background:linear-gradient(90deg,transparent,#fff);animation-duration:7s'></span>" +
            "<span class='f shoot' style='left:40%;top:5%;width:70px;height:2px;background:linear-gradient(90deg,transparent,#fff);animation-duration:11s;animation-delay:-4s'></span>"
        "sakura" -> glow(a2, 15, 10) + petals(12, a1, a2)
        "garden" -> flowers(listOf("#FF8FC7", "#9B6BFF", "#FFB86B", "#FF7B9C", "#7BC8FF", "#C58BFF")) + butterflies("#FF8FC7", "#9B6BFF", "#FFB86B") + petals(4, a2, a1)
        "sky" -> glow(a1, 85, 8) + clouds("#FFFFFF", 0.7, 10, 24, 38, 52) + birds(a1, 18, 30)
        else -> glow(a2, 50, 90) + (0 until 7).joinToString("") { i -> sp("sway", ground(2 + i * 14), 32 + (i % 3) * 8, 6 + i % 3, i, "0 0 32 46", PINE, a1, 0.35) } +
            (0 until 8).joinToString("") { i -> "<span class='f drift' style='left:${8 + i * 11}%;top:${30 + (i * 17) % 50}%;width:6px;height:6px;border-radius:50%;background:#FFE680;box-shadow:0 0 8px #FFE680;animation-duration:${7 + i}s;animation-delay:-${i * 2}s'></span>" } +
            birds(fg, 14, 26)
    }
}
