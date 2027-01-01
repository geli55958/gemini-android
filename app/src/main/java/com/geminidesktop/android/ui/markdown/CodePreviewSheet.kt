package com.geminidesktop.android.ui.markdown

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.geminidesktop.android.ui.theme.CodeFontFamily
import com.geminidesktop.android.ui.theme.GeminiTheme
import java.io.ByteArrayInputStream

/**
 * Sandboxed offline preview sheet for HTML, SVG, and Mermaid code blocks.
 * Blocks all file/content access and intercepts all external HTTP/HTTPS requests.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CodePreviewSheet(
    code: String,
    language: String,
    onDismiss: () -> Unit
) {
    val colors = GeminiTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val normalizedLang = remember(language) { language.trim().lowercase() }
    val htmlDocument = remember(code, normalizedLang, colors.isDark) {
        buildSandboxedHtml(code = code, language = normalizedLang, isDark = colors.isDark)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = colors.bgSurface,
        contentColor = colors.textPrimary,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .background(colors.textTertiary.copy(alpha = 0.45f), RoundedCornerShape(2.dp))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .navigationBarsPadding()
        ) {
            // Header bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = colors.bgSurfaceActive,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = normalizedLang.uppercase().ifBlank { "PREVIEW" },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = CodeFontFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = colors.accentPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "代码预览",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = colors.statusSuccess,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "离线沙盒模式 · 已拦截外部网络请求",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary
                            )
                        }
                    }
                }

                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭预览",
                        tint = colors.textPrimary
                    )
                }
            }

            HorizontalDivider(color = colors.borderSubtle)

            // Isolated WebView container
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.bgCanvas)
            ) {
                SandboxedWebView(
                    htmlContent = htmlDocument,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SandboxedWebView(
    htmlContent: String,
    modifier: Modifier = Modifier
) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                settings.apply {
                    javaScriptEnabled = true
                    allowFileAccess = false
                    allowContentAccess = false
                    @Suppress("DEPRECATION")
                    allowFileAccessFromFileURLs = false
                    @Suppress("DEPRECATION")
                    allowUniversalAccessFromFileURLs = false
                    domStorageEnabled = false
                    databaseEnabled = false
                    setGeolocationEnabled(false)
                    blockNetworkLoads = true
                    blockNetworkImage = true
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    builtInZoomControls = true
                    displayZoomControls = false
                    useWideViewPort = true
                    loadWithOverviewMode = true
                }

                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        val scheme = request?.url?.scheme?.lowercase()
                        if (scheme == "http" || scheme == "https" || scheme == "file" || scheme == "content") {
                            return WebResourceResponse(
                                "text/plain",
                                "utf-8",
                                403,
                                "Blocked by offline sandbox",
                                emptyMap(),
                                ByteArrayInputStream(ByteArray(0))
                            )
                        }
                        return super.shouldInterceptRequest(view, request)
                    }

                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        // Block all external navigations inside the sandbox
                        return true
                    }
                }

                loadDataWithBaseURL(null, htmlContent, "text/html", "utf-8", null)
            }
        },
        update = { webView ->
            if (webView.tag != htmlContent) {
                webView.tag = htmlContent
                webView.loadDataWithBaseURL(null, htmlContent, "text/html", "utf-8", null)
            }
        },
        onRelease = { webView ->
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.destroy()
        }
    )
}

private fun buildSandboxedHtml(code: String, language: String, isDark: Boolean): String {
    val bgHex = if (isDark) "#131314" else "#FFFFFF"
    val fgHex = if (isDark) "#E3E3E3" else "#1F1F1F"
    val cardHex = if (isDark) "#1E1F20" else "#F5F7FA"
    val borderHex = if (isDark) "#3C4043" else "#DDE1E7"
    val accentHex = if (isDark) "#A8C7FA" else "#0B57D0"
    val cspMeta =
        """<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; img-src data:;">"""

    return when (language) {
        "svg" -> """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              $cspMeta
              <style>
                html, body {
                  margin: 0; padding: 16px; min-height: 100vh; box-sizing: border-box;
                  background: $bgHex; color: $fgHex;
                  display: flex; align-items: center; justify-content: center;
                }
                svg { max-width: 100%; height: auto; display: block; }
              </style>
            </head>
            <body>$code</body>
            </html>
        """.trimIndent()

        "mermaid" -> buildOfflineMermaidHtml(
            code = code,
            bgHex = bgHex,
            fgHex = fgHex,
            cardHex = cardHex,
            borderHex = borderHex,
            accentHex = accentHex,
            cspMeta = cspMeta
        )

        else -> {
            // HTML snippet or full document
            val trimmed = code.trim()
            if (trimmed.contains("<html", ignoreCase = true) || trimmed.contains("<!doctype", ignoreCase = true)) {
                if (trimmed.contains("<head>", ignoreCase = true)) {
                    trimmed.replaceFirst(Regex("(?i)<head>"), "<head>\n$cspMeta")
                } else {
                    "$cspMeta\n$trimmed"
                }
            } else {
                """
                <!DOCTYPE html>
                <html>
                <head>
                  <meta charset="utf-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                  $cspMeta
                  <style>
                    body {
                      margin: 0; padding: 16px;
                      background: $bgHex; color: $fgHex;
                      font-family: -apple-system, BlinkMacSystemFont, "Roboto", "Noto Sans CJK SC", sans-serif;
                      line-height: 1.6;
                    }
                  </style>
                </head>
                <body>$code</body>
                </html>
                """.trimIndent()
            }
        }
    }
}

/**
 * Lightweight offline Mermaid flowchart renderer in pure HTML/JS/SVG so Mermaid diagrams
 * render cleanly inside the offline sandbox without any CDN dependency.
 */
private fun buildOfflineMermaidHtml(
    code: String,
    bgHex: String,
    fgHex: String,
    cardHex: String,
    borderHex: String,
    accentHex: String,
    cspMeta: String
): String {
    val escapedCode = code
        .replace("\\", "\\\\")
        .replace("`", "\\`")
        .replace("$", "\\$")
        .replace("</script>", "<\\/script>")

    return """
        <!DOCTYPE html>
        <html>
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width, initial-scale=1.0" />
          $cspMeta
          <style>
            body {
              margin: 0; padding: 16px;
              background: $bgHex; color: $fgHex;
              font-family: -apple-system, BlinkMacSystemFont, "Roboto", "Noto Sans CJK SC", sans-serif;
            }
            #diagram { width: 100%; overflow-x: auto; display: flex; justify-content: center; }
            pre {
              background: $cardHex; border: 1px solid $borderHex; border-radius: 12px;
              padding: 14px; overflow-x: auto; font-size: 13px; line-height: 1.5;
              font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
            }
            .note { font-size: 12px; opacity: 0.7; margin-bottom: 12px; text-align: center; }
          </style>
        </head>
        <body>
          <div id="diagram"></div>
          <script>
            (function() {
              const src = `$escapedCode`;
              const container = document.getElementById('diagram');
              const lines = src.split(/\r?\n/).map(l => l.trim()).filter(l => l && !l.startsWith('%%'));
              const nodes = new Map();
              const edges = [];

              function parseNode(raw) {
                const m = raw.match(/^([A-Za-z0-9_-]+)\s*(?:\[([^\]]+)\]|\(([^)]+)\)|\{([^}]+)\})?$/);
                if (!m) return null;
                const id = m[1];
                const label = (m[2] || m[3] || m[4] || id).replace(/^["']|["']$/g, '');
                if (!nodes.has(id)) nodes.set(id, { id, label });
                else if (m[2] || m[3] || m[4]) nodes.get(id).label = label;
                return id;
              }

              for (const line of lines) {
                if (/^(graph|flowchart)\s+/i.test(line)) continue;
                const edgeMatch = line.match(/^(.+?)\s*(?:-->|---|-\.->|==>)\s*(?:\|([^|]+)\|\s*)?(.+)$/);
                if (edgeMatch) {
                  const from = parseNode(edgeMatch[1].trim());
                  const label = edgeMatch[2] ? edgeMatch[2].trim() : '';
                  const to = parseNode(edgeMatch[3].trim());
                  if (from && to) edges.push({ from, to, label });
                }
              }

              if (nodes.size === 0) {
                container.innerHTML = '<div style="width:100%"><div class="note">Mermaid 源码预览（离线沙盒）</div><pre></pre></div>';
                container.querySelector('pre').textContent = src;
                return;
              }

              const nodeList = Array.from(nodes.values());
              const boxW = 180, boxH = 44, gapY = 38, pad = 24;
              const width = Math.max(320, boxW + pad * 2);
              const height = nodeList.length * (boxH + gapY) + pad * 2;
              const pos = new Map();
              nodeList.forEach((n, idx) => {
                pos.set(n.id, { x: (width - boxW) / 2, y: pad + idx * (boxH + gapY) });
              });

              const svgParts = [
                `<svg xmlns="http://www.w3.org/2000/svg" width="${'$'}{width}" height="${'$'}{height}" viewBox="0 0 ${'$'}{width} ${'$'}{height}">`,
                `<defs><marker id="arrow" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="6" markerHeight="6" orient="auto-start-reverse"><path d="M 0 0 L 10 5 L 0 10 z" fill="$accentHex"/></marker></defs>`
              ];

              edges.forEach(e => {
                const a = pos.get(e.from), b = pos.get(e.to);
                if (!a || !b) return;
                const x1 = a.x + boxW / 2, y1 = a.y + boxH;
                const x2 = b.x + boxW / 2, y2 = b.y;
                svgParts.push(`<line x1="${'$'}{x1}" y1="${'$'}{y1}" x2="${'$'}{x2}" y2="${'$'}{y2 - 2}" stroke="$accentHex" stroke-width="1.8" marker-end="url(#arrow)" />`);
                if (e.label) {
                  const mx = (x1 + x2) / 2 + 8, my = (y1 + y2) / 2;
                  svgParts.push(`<text x="${'$'}{mx}" y="${'$'}{my}" fill="$fgHex" font-size="11" opacity="0.8">${'$'}{e.label}</text>`);
                }
              });

              nodeList.forEach(n => {
                const p = pos.get(n.id);
                const safeLabel = n.label.replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;');
                svgParts.push(`<rect x="${'$'}{p.x}" y="${'$'}{p.y}" width="${'$'}{boxW}" height="${'$'}{boxH}" rx="10" fill="$cardHex" stroke="$borderHex" stroke-width="1.5" />`);
                svgParts.push(`<text x="${'$'}{p.x + boxW / 2}" y="${'$'}{p.y + boxH / 2 + 5}" text-anchor="middle" fill="$fgHex" font-size="13">${'$'}{safeLabel}</text>`);
              });

              svgParts.push('</svg>');
              container.innerHTML = svgParts.join('');
            })();
          </script>
        </body>
        </html>
    """.trimIndent()
}
