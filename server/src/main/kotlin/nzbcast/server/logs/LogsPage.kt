package nzbcast.server.logs

import kotlinx.html.ButtonType
import kotlinx.html.HTML
import kotlinx.html.a
import kotlinx.html.body
import kotlinx.html.button
import kotlinx.html.div
import kotlinx.html.h1
import kotlinx.html.head
import kotlinx.html.header
import kotlinx.html.id
import kotlinx.html.lang
import kotlinx.html.main
import kotlinx.html.meta
import kotlinx.html.p
import kotlinx.html.script
import kotlinx.html.span
import kotlinx.html.style
import kotlinx.html.title
import kotlinx.html.unsafe
import nzbcast.shared.LogLine

private const val ROUTE_SETTINGS = "/settings"
private const val ROUTE_LOGS_DOWNLOAD = "/logs.txt"

/** Scrollable Canopy-styled HTML viewer for [lines], with live polling, download, and clear controls. */
internal fun HTML.logsPage(lines: List<LogLine>) {
    val lastSeq = lines.lastOrNull()?.seq ?: -1L
    lang = "en"
    head {
        meta(charset = "utf-8")
        meta(
            name = "viewport",
            content = "width=device-width, initial-scale=1",
        )
        title("NzbCast logs")
        style { unsafe { raw(LOGS_STYLE) } }
    }
    body {
        div("logs-shell") {
            header {
                div("header-top") {
                    h1 { +"NzbCast logs" }
                    div("header-actions") {
                        a(
                            href = ROUTE_SETTINGS,
                            classes = "action-link",
                        ) { +"Settings" }
                        a(
                            href = ROUTE_LOGS_DOWNLOAD,
                            classes = "action-button",
                        ) {
                            attributes["download"] = "nzbcast-logs.txt"
                            +"Download"
                        }
                        button(
                            classes = "action-button action-danger",
                            type = ButtonType.button,
                        ) {
                            id = "clear-logs"
                            +"Clear"
                        }
                    }
                }
                p("muted") {
                    id = "log-status"
                    +"Updates automatically every 2 seconds."
                }
            }
            main("log-panel") {
                id = "log-panel"
                attributes["data-last-seq"] = lastSeq.toString()
                div("log-lines") {
                    id = "log-lines"
                    for (line in lines) {
                        div("log-line") {
                            span("log-time") { +line.time }
                            span("log-text") { +line.text }
                        }
                    }
                }
                p("log-empty") {
                    id = "log-empty"
                    if (lines.isNotEmpty()) attributes["hidden"] = ""
                    +"No log lines yet."
                }
            }
        }
        script { unsafe { raw(LOGS_SCRIPT) } }
    }
}

private val LOGS_STYLE = """
    :root {
      --ground: #1f2e25;
      --raised: #2b3b31;
      --field: #18241d;
      --line: #3d5044;
      --accent: #e0b45e;
      --text: #f2ebdd;
      --muted: #a9b5a0;
      --error: #ffb4ab;
      --error-background: #3b2022;
      --error-line: #b45d5d;
    }
    * { box-sizing: border-box; }
    html, body {
      height: 100%;
      margin: 0;
      font: 16px/1.45 system-ui, -apple-system, sans-serif;
      background: var(--ground);
      color: var(--text);
    }
    .logs-shell {
      display: flex;
      flex-direction: column;
      height: 100vh;
      max-width: 72rem;
      margin: 0 auto;
      padding: 1.5rem 1.25rem 1.25rem;
      gap: .9rem;
    }
    header { flex: 0 0 auto; }
    .header-top {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: .75rem 1.5rem;
    }
    h1 { margin: 0; font-size: 1.85rem; letter-spacing: -.01em; }
    .muted { margin: .3rem 0 0; color: var(--muted); font-size: .9rem; }
    .header-actions {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: .65rem;
    }
    .action-link {
      color: var(--accent);
      font-size: .9rem;
      text-underline-offset: 2px;
      margin-right: .35rem;
    }
    .action-button {
      display: inline-flex;
      align-items: center;
      padding: .38rem .85rem;
      font: inherit;
      font-size: .85rem;
      font-weight: 600;
      text-decoration: none;
      border-radius: 999px;
      border: 1px solid var(--accent);
      background: transparent;
      color: var(--accent);
      cursor: pointer;
    }
    .action-button:hover:not(:disabled) { background: rgba(224, 180, 94, 0.14); }
    .action-button:disabled { opacity: .45; cursor: not-allowed; }
    .action-danger { color: var(--error); border-color: var(--error-line); }
    .action-danger:hover:not(:disabled) { background: var(--error-background); }
    .log-panel {
      flex: 1 1 auto;
      min-height: 0;
      overflow: auto;
      padding: .9rem 1rem;
      border: 1px solid var(--line);
      border-radius: 12px;
      background: var(--field);
      font: 13.5px/1.5 ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
    }
    .log-lines {
      display: flex;
      flex-direction: column;
      gap: .15rem;
    }
    .log-line {
      display: flex;
      gap: .85rem;
      align-items: baseline;
    }
    .log-time {
      flex: 0 0 auto;
      color: var(--muted);
      user-select: none;
    }
    .log-text {
      flex: 1 1 auto;
      min-width: 0;
      white-space: pre-wrap;
      overflow-wrap: anywhere;
    }
    .log-empty {
      margin: 0;
      color: var(--muted);
    }
    [hidden] { display: none !important; }
""".trimIndent()

private val LOGS_SCRIPT = """
(function () {
  var POLL_MS = 2000;
  var BOTTOM_THRESHOLD_PX = 40;
  var panel = document.getElementById('log-panel');
  var linesElement = document.getElementById('log-lines');
  var emptyElement = document.getElementById('log-empty');
  var statusElement = document.getElementById('log-status');
  var clearButton = document.getElementById('clear-logs');
  if (!panel || !linesElement) return;

  var lastSeq = parseInt(panel.dataset.lastSeq || '-1', 10);
  if (isNaN(lastSeq)) lastSeq = -1;
  var polling = false;

  function isNearBottom() {
    return panel.scrollHeight - panel.scrollTop - panel.clientHeight <= BOTTOM_THRESHOLD_PX;
  }

  function scrollToBottom() {
    panel.scrollTop = panel.scrollHeight;
  }

  function appendLines(lines) {
    if (!Array.isArray(lines) || lines.length === 0) return;
    var follow = isNearBottom();
    var fragment = document.createDocumentFragment();
    lines.forEach(function (line) {
      var row = document.createElement('div');
      row.className = 'log-line';
      var time = document.createElement('span');
      time.className = 'log-time';
      time.textContent = line.time || '';
      var text = document.createElement('span');
      text.className = 'log-text';
      text.textContent = line.text || '';
      row.appendChild(time);
      row.appendChild(text);
      fragment.appendChild(row);
      if (typeof line.seq === 'number' && line.seq > lastSeq) {
        lastSeq = line.seq;
      }
    });
    linesElement.appendChild(fragment);
    if (emptyElement) emptyElement.hidden = true;
    if (follow) scrollToBottom();
  }

  function poll() {
    if (polling) return;
    polling = true;
    fetch('/logs?after=' + encodeURIComponent(String(lastSeq)), {
      method: 'GET',
      cache: 'no-store',
      headers: { 'Accept': 'application/json' }
    })
      .then(function (response) {
        if (!response.ok) throw new Error('HTTP ' + response.status);
        return response.json();
      })
      .then(function (lines) {
        appendLines(lines);
        if (statusElement) statusElement.textContent = 'Updates automatically every 2 seconds.';
      })
      .catch(function () {
        if (statusElement) statusElement.textContent = 'Disconnected. Retrying...';
      })
      .finally(function () {
        polling = false;
      });
  }

  if (clearButton) {
    clearButton.addEventListener('click', function () {
      clearButton.disabled = true;
      fetch('/logs', { method: 'DELETE' })
        .then(function (response) {
          if (!response.ok) throw new Error('HTTP ' + response.status);
          linesElement.innerHTML = '';
          if (emptyElement) emptyElement.hidden = false;
        })
        .catch(function () {
          if (statusElement) statusElement.textContent = 'Could not clear logs.';
        })
        .finally(function () {
          clearButton.disabled = false;
        });
    });
  }

  scrollToBottom();
  window.setInterval(poll, POLL_MS);
})();
""".trimIndent()
