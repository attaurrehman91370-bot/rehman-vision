package com.personal.aivideostudio

data class VcsFilterPreset(
    val name: String,
    val category: String,
    val saturation: Float,
    val lightness: Float,
    val contrast: Float,
    val tintRgb: Int,
    val tintAlpha: Int
)

data class VcsAnimationPreset(
    val name: String,
    val kind: String,
    val category: String,
    val motion: String,
    val intensity: Float
)

data class VcsSoundPreset(
    val name: String,
    val category: String,
    val wave: String,
    val startHz: Double,
    val endHz: Double,
    val durationMs: Int
)

object VcsPresetCatalog {
    private val filterRows = listOf(
        "Cinematic Gold|Cinematic|8|3|1.12|16753920|30",
        "Cinematic Blue|Cinematic|-8|-2|1.14|2657535|28",
        "Film Print|Film|12|-3|1.18|11167052|24",
        "Kodak Warm|Film|15|2|1.10|16744448|26",
        "Fuji Cool|Film|4|1|1.08|3375103|24",
        "Faded 70s|Retro|-18|8|0.88|14528963|28",
        "Vintage Sepia|Retro|-35|3|1.02|10832445|48",
        "Retro Chrome|Retro|22|1|1.20|16747520|18",
        "Noir Deep|Monochrome|-100|-4|1.32|0|0",
        "Noir Soft|Monochrome|-100|8|0.92|0|0",
        "Silver Screen|Monochrome|-100|2|1.12|8421504|12",
        "Arctic|Cool|12|4|1.08|255|24",
        "Glacier|Cool|18|7|1.04|3375103|26",
        "Midnight Blue|Cool|-5|-8|1.24|13158|42",
        "Ocean Teal|Cool|18|-1|1.10|33023|30",
        "Tropical Aqua|Cool|28|6|1.12|65535|24",
        "Sunset|Warm|22|4|1.12|16737792|34",
        "Golden Hour|Warm|18|7|1.08|16757504|30",
        "Amber Glow|Warm|12|3|1.06|16747520|38",
        "Desert Sand|Warm|-8|8|0.98|14596317|34",
        "Rose Gold|Warm|10|5|1.08|16737945|28",
        "Pastel Dream|Pastel|-22|14|0.90|16761035|24",
        "Soft Cream|Pastel|-15|10|0.94|16773091|28",
        "Lavender Mist|Pastel|2|8|1.02|13061725|30",
        "Mint Soft|Pastel|12|8|0.98|10079487|28",
        "Peach Bloom|Pastel|14|8|1.02|16757330|28",
        "Vivid Pop|Creative|48|2|1.24|16711935|10",
        "Electric|Creative|38|-2|1.30|65535|14",
        "Neon Night|Creative|30|-8|1.34|16711935|22",
        "Cyberpunk|Creative|25|-5|1.28|16711935|30",
        "Emerald|Creative|22|0|1.16|32768|26",
        "Forest|Nature|16|-3|1.12|2263842|22",
        "Moss|Nature|-5|2|1.02|7763574|32",
        "Autumn Leaves|Nature|24|1|1.14|13395456|28",
        "Earth Tone|Nature|-12|-1|1.08|10053171|30",
        "Spring Fresh|Nature|26|7|1.06|8453888|18",
        "Clean Bright|Clean|4|8|1.06|16777215|10",
        "Matte|Clean|-12|5|0.90|7368816|16",
        "Natural|Clean|0|0|1.00|0|0",
        "Portrait Soft|Portrait|-5|5|0.96|16764057|14",
        "Skin Tone|Portrait|4|3|1.02|16761035|12",
        "Food Rich|Lifestyle|32|3|1.18|16744448|18",
        "Food Fresh|Lifestyle|24|5|1.10|65280|14",
        "Travel Pop|Lifestyle|30|2|1.16|255|14",
        "Documentary|Lifestyle|-5|-2|1.18|0|0",
        "Islamic Warm|Lifestyle|6|4|1.04|16757504|16",
        "Dramatic|Cinematic|-12|-6|1.38|1118481|18",
        "Moody|Cinematic|-18|-8|1.26|1973790|26",
        "Bright Airy|Clean|-8|14|0.96|16777215|18",
        "Deep Contrast|Clean|6|-4|1.42|0|0",
        "Soft Focus|Portrait|-10|6|0.92|16761035|16"
    )
    val filters: List<VcsFilterPreset> = filterRows.take(50).map { row ->
        val p = row.split("|")
        VcsFilterPreset(p[0], p[1], p[2].toFloat(), p[3].toFloat(), p[4].toFloat(),
            p[5].toInt(), p[6].toInt())
    }

    private val inNames = listOf(
        "Documentary Rise","Documentary Reveal","Documentary Drift","Documentary Focus","Documentary Pan","Documentary Push","Documentary Pull","Documentary Aperture","Documentary Horizon","Documentary Story","Documentary Light",
        "Islamic Noor","Islamic Crescent","Islamic Dawn","Islamic Lantern","Islamic Grace","Islamic Bloom","Islamic Serenity","Islamic Arch","Islamic Radiance","Islamic Page","Islamic Reflection",
        "Nature Sunrise","Nature Breeze","Nature Bloom","Nature Ripple","Nature Leaf","Nature Mist","Nature Horizon","Nature Waterfall","Nature Flight","Nature Meadow","Nature Aurora",
        "Documentary Focus Plus","Documentary Slow Reveal","Documentary Frame","Documentary Lens","Documentary Chapter","Islamic Geometric","Islamic Golden Light","Islamic Pattern","Islamic Minaret","Nature Petal","Nature Dew","Nature Forest","Nature Ocean","Nature Feather","Nature Cloud","Nature Sunbeam","Documentary Rack Focus","Documentary Whip Reveal","Documentary Dolly In","Documentary Crane Rise","Documentary Parallax Depth","Documentary Iris Reveal","Documentary Lens Sweep","Documentary Focus Pull","Documentary Slide Reveal","Documentary Slow Zoom","Documentary Tracking Push","Documentary Light Leak","Islamic Calligraphy Reveal","Islamic Crescent Sweep","Islamic Noor Bloom","Islamic Arch Reveal","Islamic Geometric Wipe","Islamic Lantern Glow","Islamic Elegant Rise","Islamic Pattern Unfold","Islamic Golden Rays","Islamic Dome Reveal","Islamic Soft Focus","Nature Macro Bloom","Nature Ocean Reveal","Nature Leaf Unfurl","Nature Water Ripple","Nature Mountain Rise","Nature Sunburst","Nature Mist Drift","Nature Petal Unfold","Nature Forest Parallax","Nature Feather Glide","Nature Aurora Reveal","Nature River","Documentary Depth","Documentary Spotlight"
    )
    private val outNames = listOf(
        "Documentary Fade Out","Documentary Drift Out","Documentary Pull Out","Documentary Dissolve","Documentary Focus Out","Documentary Pan Out","Documentary Horizon Out","Documentary Story Out","Documentary Light Out","Documentary Lens Out","Documentary Chapter Out",
        "Islamic Noor Out","Islamic Crescent Out","Islamic Dawn Out","Islamic Lantern Out","Islamic Grace Out","Islamic Bloom Out","Islamic Serenity Out","Islamic Arch Out","Islamic Radiance Out","Islamic Page Out","Islamic Reflection Out",
        "Nature Sunset Out","Nature Breeze Out","Nature Bloom Out","Nature Ripple Out","Nature Leaf Out","Nature Mist Out","Nature Horizon Out","Nature Waterfall Out","Nature Flight Out","Nature Meadow Out","Nature Aurora Out",
        "Documentary Fade Plus","Documentary Slow Exit","Documentary Frame Out","Documentary Lens Drift Out","Documentary Chapter Sweep Out","Islamic Geometric Out","Islamic Golden Light Out","Islamic Pattern Out","Islamic Minaret Out","Nature Petal Out","Nature Dew Out","Nature Forest Out","Nature Ocean Out","Nature Feather Out","Nature Cloud Out","Nature Sunbeam Out","Documentary Rack Focus Out","Documentary Whip Exit","Documentary Dolly Back","Documentary Crane Descent","Documentary Parallax Exit","Documentary Iris Close","Documentary Lens Sweep Out","Documentary Focus Pull Out","Documentary Slide Exit","Documentary Slow Pullback","Documentary Tracking Retreat","Islamic Calligraphy Fade Out","Islamic Crescent Sweep Out","Islamic Noor Dim","Islamic Arch Close","Islamic Geometric Fold","Islamic Lantern Fade","Islamic Elegant Descent","Islamic Pattern Unfold Out","Islamic Golden Rays Fade","Islamic Dome Fade Out","Islamic Soft Focus Out","Nature Macro Fade","Nature Ocean Retreat","Nature Leaf Fall","Nature Ripple Fade","Nature Mountain Dusk","Nature Sunburst Fade","Nature Mist Dissolve","Nature Petal Close","Nature Forest Parallax Out","Nature Feather Drift Out","Nature Aurora Fade","Nature River Out","Documentary Depth Out","Documentary Spotlight Out"
    )
    private val comboNames = listOf(
        "Documentary Rise + Fade","Documentary Zoom + Pan","Documentary Focus + Drift","Documentary Push + Fade","Documentary Reveal + Zoom","Documentary Horizon + Fade","Documentary Lens + Light","Documentary Story + Zoom","Documentary Depth + Pan","Documentary Frame + Fade","Documentary Spotlight + Rise","Documentary Chapter + Reveal",
        "Islamic Noor + Fade","Islamic Crescent + Rise","Islamic Dawn + Zoom","Islamic Lantern + Glow","Islamic Grace + Drift","Islamic Bloom + Fade","Islamic Serenity + Zoom","Islamic Arch + Reveal","Islamic Radiance + Rise","Islamic Page + Fade","Islamic Reflection + Drift",
        "Nature Sunrise + Fade","Nature Breeze + Drift","Nature Bloom + Zoom","Nature Ripple + Fade","Nature Leaf + Float","Nature Mist + Reveal","Nature Horizon + Rise","Nature Waterfall + Zoom","Nature Flight + Drift","Nature Meadow + Fade","Nature Aurora + Glow",
        "Documentary Parallax","Documentary Cinematic Sweep","Documentary Slow Push","Documentary Deep Focus","Islamic Ornament Reveal","Islamic Pattern Drift","Islamic Light Sweep","Islamic Elegant Rise","Nature Petal Drift","Nature Water Flow","Nature Forest Push","Nature Cloud Float","Nature Sunflare","Nature River Sweep","Documentary Rack Focus + Dolly","Documentary Whip Pan + Zoom","Documentary Parallax + Light Sweep","Documentary Iris + Push In","Documentary Crane + Fade","Documentary Tracking + Focus Pull","Documentary Lens + Depth Drift","Documentary Reveal + Motion Blur","Documentary Slow Push + Grain","Documentary Horizon + Parallax","Documentary Spotlight + Zoom","Islamic Calligraphy + Noor Glow","Islamic Crescent + Geometric Reveal","Islamic Lantern + Light Sweep","Islamic Arch + Parallax","Islamic Pattern + Slow Zoom","Islamic Golden Rays + Fade","Islamic Dome + Elegant Rise","Islamic Ornament + Focus Pull","Islamic Noor + Soft Drift","Islamic Mandala + Reveal","Islamic Grace + Light Bloom","Nature Macro + Focus Pull","Nature Ocean + Parallax","Nature Leaf + Wind Drift","Nature Water + Ripple Zoom","Nature Mountain + Crane Rise","Nature Sun + Lens Flare","Nature Mist + Slow Reveal","Nature Petal + Orbit","Nature Forest + Depth Push","Nature Feather + Glide","Nature Aurora + Light Sweep","Nature Feather Float","Nature Star Trail","Nature Seasonal Reveal"
    )
    private fun category(name: String): String = when {
        name.startsWith("Islamic") -> "Islamic"
        name.startsWith("Nature") -> "Nature"
        else -> "Documentary"
    }
    private fun motion(name: String): String {
        val s = name.lowercase()
        return when {
            "fade" in s || "dissolve" in s -> "Fade"
            "zoom" in s || "push" in s || "pull" in s -> "Zoom"
            "pan" in s || "sweep" in s || "drift" in s || "flow" in s -> "Slide"
            "rise" in s || "float" in s || "breeze" in s -> "Rise"
            "rotate" in s || "orbit" in s || "crescent" in s -> "Rotate"
            "ripple" in s || "water" in s -> "Ripple"
            "reveal" in s || "aperture" in s || "focus" in s -> "Reveal"
            "glow" in s || "light" in s || "sun" in s || "noor" in s -> "Glow"
            else -> "Zoom"
        }
    }
    val animations: List<VcsAnimationPreset> =
        inNames.mapIndexed { i, n -> VcsAnimationPreset(n, "In", category(n), motion(n), 0.35f + (i % 17) * 0.04f) } +
        outNames.mapIndexed { i, n -> VcsAnimationPreset(n, "Out", category(n), motion(n), 0.35f + (i % 17) * 0.04f) } +
        comboNames.mapIndexed { i, n -> VcsAnimationPreset(n, "Combo", category(n), motion(n), 0.35f + (i % 17) * 0.04f) }

    private val soundRows = listOf(
        "Soft Whoosh|Motion|sweep|420|1800|900","Fast Whoosh|Motion|sweep|700|2600|500","Deep Whoosh|Motion|sweep|180|900|1100","Reverse Whoosh|Motion|reverse|1600|240|1000","Air Swipe|Motion|sweep|900|2100|450","Cinematic Pass|Motion|sweep|250|1400|1500","Riser Short|Motion|rise|180|1200|1200","Riser Long|Motion|rise|100|1800|2400","Falling Sweep|Motion|fall|1500|180|1200","Magic Sweep|Motion|sweep|500|2200|1300",
        "Soft Pop|UI|pop|720|420|220","Sharp Click|UI|click|2100|900|90","Button Tap|UI|click|1200|700|130","Double Click|UI|double|1600|700|260","Notification|UI|ping|880|1320|500","Message Ping|UI|ping|660|990|420","Success Chime|UI|chime|660|1320|800","Error Buzz|UI|buzz|180|90|350","Toggle On|UI|chime|520|1040|280","Toggle Off|UI|fall|800|300|280",
        "Bass Boom|Impact|boom|90|42|900","Deep Impact|Impact|boom|120|48|1200","Sub Drop|Impact|boom|140|35|1500","Cinematic Hit|Impact|boom|220|55|700","Metal Hit|Impact|clang|1100|220|450","Wood Knock|Impact|knock|260|130|240","Punch Hit|Impact|boom|180|60|350","Crash Hit|Impact|crash|1300|120|850","Thunder Impact|Impact|thunder|100|38|1800","Short Thump|Impact|boom|150|70|250",
        "Bird Chirp|Nature|chirp|1800|2400|650","Forest Birds|Nature|chirp|1200|2600|1800","Ocean Wave|Nature|noise|180|420|2200","Soft Rain|Nature|noise|400|700|2200","Heavy Rain|Nature|noise|250|500|2400","Wind Gust|Nature|noise|160|500|1800","River Flow|Nature|noise|300|900|2200","Cricket Night|Nature|chirp|2600|3400|1900","Frog Croak|Nature|croak|180|110|650","Leaves Rustle|Nature|noise|700|1200|1500",
        "Warm Drone|Ambient|drone|110|165|2400","Dark Atmosphere|Ambient|drone|55|82|2400","Calm Pad|Ambient|pad|220|330|2400","Mystery Tone|Ambient|drone|130|196|2200","Space Ambience|Ambient|pad|90|440|2400","Dream Texture|Ambient|pad|330|495|2200","Temple Air|Ambient|drone|174|261|2400","Soft Hum|Ambient|drone|120|180|2000","Night Atmosphere|Ambient|pad|75|150|2400","Hopeful Atmosphere|Ambient|pad|260|390|2400"
    )
    val sounds: List<VcsSoundPreset> = soundRows.map { row ->
        val p = row.split("|")
        VcsSoundPreset(p[0], p[1], p[2], p[3].toDouble(), p[4].toDouble(), p[5].toInt())
    }
}
