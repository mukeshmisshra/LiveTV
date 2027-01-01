package app.livetv.home

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The picture that is playing, for the glass buttons to look through. */
class Behind(val layer: GraphicsLayer) {
    private var drawn = 0
    var frame by mutableIntStateOf(0); private set
    fun next() { frame = ++drawn } // reading [frame] here would draw for ever
}

fun Modifier.seenThroughGlass(behind: Behind) = graphicsLayer().drawWithContent {
    behind.layer.record { this@drawWithContent.drawContent() }
    drawLayer(behind.layer)
    behind.next()
}

/** Clear glass that bends the picture at its edges. White words on it stay readable on any channel: the brighter the picture, the more it is dimmed. */
@Composable
fun Modifier.glass(behind: Behind?, corner: Dp = 44.dp, color: Color? = null): Modifier {
    if (behind == null || Build.VERSION.SDK_INT < 33) { // older phones cannot bend a picture
        val shape = RoundedCornerShape(corner)
        return background((color ?: Color(0xFF101A2B)).copy(alpha = 0.66f), shape).border(1.dp, Color(0x66FFFFFF), shape)
    }
    val pane = rememberGraphicsLayer()
    var at by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { at = it.positionInRoot() }.drawWithCache {
        if (!size.isEmpty()) pane.renderEffect = lens(size, corner.toPx(), color, density).asComposeRenderEffect()
        onDrawBehind {
            if (behind.frame >= 0) pane.record { translate(-at.x, -at.y) { drawLayer(behind.layer) } } // anew for every frame of the video
            drawLayer(pane)
        }
    }
}

/** A tile of coloured glass: light falls in at the top, gathers at the bottom and runs along the rim. Without a [color] only that light, over a picture. Plain gradients, so it is the same on every phone. */
fun Modifier.glassTile(color: Color?, corner: Dp) = drawWithCache {
    val (w, h) = size
    // A little of what is behind shines through.
    val body = color?.let { Brush.verticalGradient(0f to lerp(it, Color.White, 0.16f).copy(alpha = 0.95f), 0.5f to it.copy(alpha = 0.92f), 1f to lerp(it, Color.Black, 0.18f).copy(alpha = 0.95f)) }
    val gathered = Brush.radialGradient(listOf((color?.let { lerp(it, Color.White, 0.5f) } ?: Color.White).copy(alpha = if (color == null) 0.2f else 0.85f), Color.Transparent), Offset(w * 0.6f, h * 1.15f), w * 0.7f)
    val fallen = Brush.radialGradient(listOf(Color.White.copy(alpha = 0.3f), Color.Transparent), Offset(w * 0.12f, -h * 0.12f), w * 0.72f)
    val rim = Brush.linearGradient(0f to Color.White.copy(alpha = 0.95f), 0.32f to Color.White.copy(alpha = 0.34f), 0.62f to Color.White.copy(alpha = 0.14f), 1f to Color.White.copy(alpha = 0.75f))
    val line = 1.2.dp.toPx()
    onDrawWithContent {
        if (body == null) drawContent() else drawRect(body)
        drawRect(gathered)
        drawRect(fallen)
        // The bright rim, and its light fading away into the glass.
        for (i in 0..6) {
            val inset = line * (i + 0.5f)
            val far = 1 - i / 7f
            drawRoundRect(rim, Offset(inset, inset), Size(w - 2 * inset, h - 2 * inset), CornerRadius(corner.toPx() - inset), if (i == 0) 1f else 0.34f * far * far, Stroke(line))
        }
        if (body != null) drawContent()
    }
}

@RequiresApi(33)
private fun lens(size: Size, corner: Float, color: Color?, dp: Float): RenderEffect {
    val shader = RuntimeShader(LENS)
    shader.setFloatUniform("size", size.width, size.height)
    shader.setFloatUniform("corner", minOf(corner, size.minDimension / 2))
    shader.setFloatUniform("dp", dp)
    val c = color ?: Color.Transparent
    shader.setFloatUniform("tint", c.red, c.green, c.blue, if (color == null) 0f else 0.6f)
    return RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(shader, "content"), RenderEffect.createBlurEffect(2 * dp, 2 * dp, Shader.TileMode.CLAMP))
}

private const val LENS = """
uniform shader content;
uniform float2 size;
uniform float corner;
uniform float dp;
uniform float4 tint;

float edge(float2 p) { // how far outside the glass; negative inside
  float2 q = abs(p) - size * 0.5 + corner;
  return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - corner;
}

half4 main(float2 at) {
  float2 p = at - size * 0.5;
  float d = edge(p);
  if (d > 0.5) return half4(0.0);
  float2 n = float2(edge(p + float2(1.0, 0.0)) - edge(p - float2(1.0, 0.0)), edge(p + float2(0.0, 1.0)) - edge(p - float2(0.0, 1.0)));
  n /= max(length(n), 0.001);

  // The rounded rim bends the light, a little more for blue than for red.
  float x = clamp(1.0 + d / (18.0 * dp), 0.0, 1.0);
  float2 bend = -n * (1.0 - sqrt(1.0 - x * x)) * 34.0 * dp;
  half3 c = half3(content.eval(at + bend * 0.92).r, content.eval(at + bend).g, content.eval(at + bend * 1.08).b);

  // Dims bright pictures; never brighter than white words need (4.5 to 1).
  half l = dot(c, half3(0.2126, 0.7152, 0.0722));
  c = clamp(mix(half3(l), c, 1.15), 0.0, 1.0) * (0.7 / (0.7 + l)) * 0.9 + 0.08;
  c = mix(c, half3(tint.rgb), half(tint.a));

  // Light on the rim, from the upper left and its answer at the lower right.
  float shine = abs(dot(n, float2(-0.55, -0.835)));
  float rim = smoothstep(-1.8 * dp, -0.4 * dp, d);
  c += half(rim * (0.18 + 0.55 * shine * shine) + 0.10 * x * x * shine);
  return half4(min(c, half3(1.0)), 1.0) * half(clamp(0.5 - d, 0.0, 1.0));
}
"""
