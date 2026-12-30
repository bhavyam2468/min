package dev.bhavyam.min.theme

/**
 * The two wallpaper effects drawn by the GPU itself (AGSL, Android 13 and later).
 *
 * [GLASS] is reeded glass, tuned by eye against stock photos and reference renders. Each reed is a
 * half-cylinder lens, so it shows a mirrored, squeezed slice of a strip wider than itself, bent
 * hardest at its edges, where it also stretches the photo up and down (about the screen's middle),
 * so a shape doesn't stop at a reed's edge but runs on along it in a spike. Light
 * pools toward one side of each reed, its lit edge is a hairline of light and its far one a hairline
 * of shade, and the whole is a little more contrasty. How glossy it
 * is ([gloss]) is the Blur layer's doing: unblurred, the glass is clear and wet-looking (colours
 * richer, darks deeper, and one broad soft reflection of a window lying across the whole pane, its
 * edge bowed a little by each reed, never a stripe per reed); blurred, it is frosted and a little
 * milky. [bleed] (the Dreamy layer) splits each reed's light into its colours, most at the reed's ends: seven taps across the spectrum.
 *
 * [GRAIN] is film grain: a hash of each pixel's position, so it never repeats in tiles.
 */
object WallShaders {

    const val CONTENT = "content"

    const val GLASS = """
        uniform shader content;
        uniform float rib;
        uniform float gloss;
        uniform float bleed;
        uniform float2 size;

        // How far across a reed its bend reaches, and how much wider a strip it shows than itself.
        const float GAIN = 0.9;
        const float SQUEEZE = 3.4;
        // How much taller the photo shows at a reed's very edge (none at its middle).
        const float BEND = 0.7;
        // Colour bleed: how far the spectrum's ends part (share of the bend), and how much more at the ends.
        const float DISPERSE = 0.6;
        const float ENDS = 1.6;
        // Light pooling to one side; the edge hairlines' widths (share of a reed) and strength; contrast.
        const float POOL = 0.18;
        const float LIGHT_LINE = 0.031;
        const float SHADE_LINE = 0.041;
        const float EDGE = 0.55;
        const float SHADE = 0.33;
        const float CONTRAST = 0.12;
        // Gloss at full: how much richer the colours and deeper the darks; the window's reflection:
        // its slant, where it lies down the pane, its half-width, how much each reed bows it, its strength.
        const float WET = 0.25;
        const float DEEP = 0.25;
        const float SLANT = 0.55;
        const float WINDOW_AT = 0.55;
        const float WINDOW_HALF = 0.35;
        const float BOW = 0.15;
        const float WINDOW = 0.22;
        // Frost's milky lift at full.
        const float MILK = 0.06;

        // Past the photo's side the bend sees the photo mirrored, not its last column smeared.
        float3 tap(float2 p, float off) {
            float x = size.x - abs(size.x - abs(p.x + off));
            return float3(content.eval(float2(x, p.y)).rgb);
        }

        half4 main(float2 p) {
            float x = fract(p.x / rib) * 2.0 - 1.0;
            float h = sqrt(max(1.0 - x * x, 0.0001));
            float t = x / h * GAIN;
            float e = exp(-2.0 * abs(t));
            float off = -sign(t) * (1.0 - e) / (1.0 + e) * rib * SQUEEZE / (2.0 * GAIN);
            float k = 1.0 - h;
            float2 q = float2(p.x, size.y * 0.5 + (p.y - size.y * 0.5) / (1.0 + BEND * k * k * k));
            float3 c;
            if (bleed > 0.0) {
                // Red to violet, each tap weighted so the seven add up to white.
                float s = (DISPERSE + ENDS * x * x) * bleed;
                c = tap(q, off * (1.0 - s)) * float3(0.375, 0.0, 0.0)
                    + tap(q, off * (1.0 - 0.6667 * s)) * float3(0.375, 0.0556, 0.0)
                    + tap(q, off * (1.0 - 0.3333 * s)) * float3(0.25, 0.2778, 0.0)
                    + tap(q, off) * float3(0.0, 0.3333, 0.0)
                    + tap(q, off * (1.0 + 0.3333 * s)) * float3(0.0, 0.2778, 0.25)
                    + tap(q, off * (1.0 + 0.6667 * s)) * float3(0.0, 0.0556, 0.375)
                    + tap(q, off * (1.0 + s)) * float3(0.0, 0.0, 0.375);
            } else {
                c = tap(q, off);
            }
            float luma = (c.r + c.g + c.b) / 3.0;
            c = clamp(luma + (c - luma) * (1.0 + WET * gloss), 0.0, 1.0);
            c = pow(c, float3(1.0 + DEEP * gloss));
            c *= 1.0 + POOL * (0.8 * x - 0.1);
            float u = p.x / size.x * SLANT + p.y / size.y - BOW * (1.0 - h);
            float w = clamp(1.0 - abs(u - WINDOW_AT) / WINDOW_HALF, 0.0, 1.0);
            c += (1.0 - c) * w * w * WINDOW * gloss;
            float fromLeft = (x + 1.0) * 0.5 / LIGHT_LINE;
            float fromRight = (1.0 - x) * 0.5 / SHADE_LINE;
            c += clamp(1.0 - fromLeft, 0.0, 1.0) * EDGE * (0.35 + 0.65 * c);
            c *= 1.0 - clamp(1.0 - fromRight, 0.0, 1.0) * SHADE;
            c = (c - 0.5) * (1.0 + CONTRAST) + 0.5;
            c = mix(c, float3(1.0), (1.0 - gloss) * MILK);
            half a = content.eval(p).a;
            return half4(half3(clamp(c, 0.0, 1.0)) * a, a);
        }
    """

    const val GRAIN = """
        uniform float amount;

        half4 main(float2 p) {
            float3 q = fract(float3(floor(p).xyx) * 0.1031);
            q += dot(q, q.yzx + 33.33);
            float n = fract((q.x + q.y) * q.z);
            return half4(half3(n), 1.0) * amount;
        }
    """
}
