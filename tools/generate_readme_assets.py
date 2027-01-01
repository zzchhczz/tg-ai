#!/usr/bin/env python3
"""Generates the TG AI README artwork (no external dependencies).

Run from the repository root:
    python3 tools/generate_readme_assets.py
"""
from __future__ import annotations

from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "assets"
ASSETS.mkdir(exist_ok=True)

ACCENT = "#8fa8ff"
ACCENT_DEEP = "#5b6cff"
PINK = "#ff8fa3"
MUTED = "#a9b6d6"
TEXT = "#f4f7ff"
MONO = "ui-monospace, 'JetBrains Mono', 'SF Mono', Consolas, monospace"
SANS = "'Segoe UI', -apple-system, BlinkMacSystemFont, 'Helvetica Neue', Arial, sans-serif"


def pill(x: float, y: float, text: str, size: float = 16.5, h: float = 40.0, color: str = ACCENT) -> str:
    w = len(text) * size * 0.61 + 42
    return (
        f'<rect x="{x:.1f}" y="{y:.1f}" width="{w:.1f}" height="{h}" rx="{h/2:.1f}" '
        f'fill="{color}" fill-opacity=".14" stroke="{color}" stroke-opacity=".5" stroke-width="1.2"/>'
        f'<text x="{x + w/2:.1f}" y="{y + h*0.66:.1f}" text-anchor="middle" font-family="{SANS}" '
        f'font-size="{size}" font-weight="600" fill="{TEXT}">{text}</text>'
    )


def hero(lang: str) -> str:
    ru = lang == "ru"
    eyebrow = "ANDROID · KOTLIN · ИИ-АВТООТВЕТЧИК TELEGRAM" if ru else "ANDROID · KOTLIN · TELEGRAM AI AUTO-RESPONDER"
    sub1 = "Твой Telegram отвечает с ИИ." if ru else "Your Telegram replies with AI."
    sub2 = "Без сервера и терминала: войди, вставь ключ, выбери чаты, нажми «Запустить»." if ru else "No server, no terminal: sign in, paste a key, pick chats, press Start."
    sub3 = "OpenRouter · OpenAI-совместимые · Gemini · 3 стеклянные темы" if ru else "OpenRouter · OpenAI-compatible · Gemini · 3 glass themes"
    badges = (
        ["MINIMAL", "LIQUID GLASS", "FROSTED GLASS", "GPL-3.0"]
        if not ru
        else ["MINIMAL", "LIQUID GLASS", "FROSTED GLASS", "GPL-3.0"]
    )
    badge_svg = []
    bx = 62.0
    colors = [ACCENT, ACCENT_DEEP, PINK, "#7dd3fc"]
    for i, b in enumerate(badges):
        badge_svg.append(pill(bx, 476, b, 15.5, 40, colors[i % len(colors)]))
        bx += len(b) * 15.5 * 0.61 + 42 + 12
    badge_svg = "".join(badge_svg)

    chat_in = "ты где?" if ru else "where are you?"
    chat_out = "щас приду, жди)" if ru else "omw, wait)"
    chat_in2 = "скинь 500 руб" if ru else "send me 500"
    chat_skip = "пропуск: стоп-слово" if ru else "skip: stop word"
    bot_on = "БОТ РАБОТАЕТ" if ru else "BOT RUNNING"
    model_pill = "openrouter · gpt-4o-mini"
    card_title = "Изучение стиля" if ru else "Learn my style"
    card_sub = "моих 41 · чужих 30 · 3 чата" if ru else "mine 41 · others 30 · 3 chats"
    typing = "печатает…" if ru else "typing…"

    return f'''<svg xmlns="http://www.w3.org/2000/svg" width="1280" height="600" viewBox="0 0 1280 600" fill="none" role="img" aria-label="TG AI — Telegram AI auto-responder for Android with three glass themes">
<defs>
<linearGradient id="hbg" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#0b1230"/><stop offset=".55" stop-color="#070a18"/><stop offset="1" stop-color="#05060d"/></linearGradient>
<linearGradient id="gglass" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#fff" stop-opacity=".08"/><stop offset="1" stop-color="#fff" stop-opacity=".02"/></linearGradient>
<linearGradient id="gglassStroke" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#fff" stop-opacity=".5"/><stop offset=".32" stop-color="#fff" stop-opacity=".1"/><stop offset="1" stop-color="#fff" stop-opacity=".22"/></linearGradient>
<linearGradient id="htitle" gradientUnits="userSpaceOnUse" x1="60" y1="120" x2="700" y2="225"><stop offset="0" stop-color="#fff"/><stop offset=".55" stop-color="#dbe4ff"/><stop offset="1" stop-color="{ACCENT}"/></linearGradient>
<linearGradient id="btn" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="{ACCENT_DEEP}"/><stop offset="1" stop-color="{PINK}"/></linearGradient>
<linearGradient id="outbubble" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="{ACCENT_DEEP}"/><stop offset="1" stop-color="#8b5cf6"/></linearGradient>
<filter id="hblur" x="-80%" y="-80%" width="260%" height="260%"><feGaussianBlur stdDeviation="82"/></filter>
<filter id="hdrop" x="-25%" y="-25%" width="150%" height="165%"><feGaussianBlur in="SourceAlpha" stdDeviation="9" result="b"/><feOffset in="b" dx="0" dy="12" result="o"/><feFlood flood-color="#04060f" flood-opacity=".6" result="c"/><feComposite in="c" in2="o" operator="in" result="s"/><feMerge><feMergeNode in="s"/><feMergeNode in="SourceGraphic"/></feMerge></filter>
<clipPath id="hround"><rect x="0" y="0" width="1280" height="600" rx="28"/></clipPath>
</defs>
<rect width="1280" height="600" rx="28" fill="url(#hbg)"/>
<circle cx="1120" cy="20" r="230" fill="#5b6cff" opacity=".34" filter="url(#hblur)" clip-path="url(#hround)"><animate attributeName="opacity" values=".34;.46;.34" dur="7s" repeatCount="indefinite"/></circle>
<circle cx="980" cy="590" r="190" fill="#ff8fa3" opacity=".22" filter="url(#hblur)" clip-path="url(#hround)"><animate attributeName="opacity" values=".22;.34;.22" dur="9s" begin="1.2s" repeatCount="indefinite"/></circle>
<circle cx="60" cy="590" r="180" fill="#7dd3fc" opacity=".12" filter="url(#hblur)" clip-path="url(#hround)"/>
<rect x="16" y="16" width="1248" height="568" rx="22" fill="url(#gglass)" stroke="url(#gglassStroke)" stroke-width="1.4"/>
<rect x="56" y="17.5" width="480" height="1.4" rx=".7" fill="#fff" opacity=".32"/>
<text x="62" y="88" font-family="{MONO}" font-size="23" letter-spacing="2.2" fill="{PINK}">{eyebrow}</text>
<g filter="url(#hdrop)"><text x="58" y="204" font-family="{SANS}" font-size="124" font-weight="800" letter-spacing="-1.5" fill="url(#htitle)">TG AI</text></g>
<rect x="62" y="230" width="104" height="5" rx="2.5" fill="{ACCENT}" opacity=".8"/>
<text x="62" y="290" font-family="{SANS}" font-size="35" font-weight="650" fill="{TEXT}">{sub1}</text>
<text x="62" y="336" font-family="{SANS}" font-size="23" fill="{MUTED}">{sub2}</text>
<text x="62" y="378" font-family="{SANS}" font-size="22" fill="{MUTED}">{sub3}</text>
{badge_svg}

<!-- floating style card -->
<g filter="url(#hdrop)">
<rect x="62" y="530" width="0" height="0" rx="0" fill="none"/>
</g>

<!-- floating "learn my style" card behind phone -->
<g filter="url(#hdrop)">
<rect x="628" y="422" width="292" height="126" rx="24" fill="#0b1024" fill-opacity=".82" stroke="url(#gglassStroke)" stroke-width="1.4"/>
<rect x="628" y="422" width="292" height="126" rx="24" fill="url(#gglass)"/>
</g>
<circle cx="662" cy="456" r="17" fill="{ACCENT}" fill-opacity=".16" stroke="{ACCENT}" stroke-opacity=".5" stroke-width="1.2"/>
<path d="M655 456 L660 461 L670 450" stroke="{ACCENT}" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" fill="none"/>
<text x="688" y="457" font-family="{SANS}" font-size="17.5" font-weight="700" fill="{TEXT}">{card_title}</text>
<text x="646" y="488" font-family="{SANS}" font-size="14" fill="{MUTED}">{card_sub}</text>
<rect x="646" y="502" width="256" height="9" rx="4.5" fill="#fff" fill-opacity=".08"/>
<rect x="646" y="502" width="176" height="9" rx="4.5" fill="{ACCENT_DEEP}" fill-opacity=".85"/>
<rect x="646" y="520" width="256" height="9" rx="4.5" fill="#fff" fill-opacity=".08"/>
<rect x="646" y="520" width="104" height="9" rx="4.5" fill="{PINK}" fill-opacity=".8"/>

<!-- phone mockup -->
<g transform="rotate(-4 1090 310)" filter="url(#hdrop)">
<rect x="934" y="66" width="300" height="512" rx="46" fill="#0b1024" fill-opacity=".88" stroke="url(#gglassStroke)" stroke-width="1.7"/>
<rect x="934" y="66" width="300" height="512" rx="46" fill="url(#gglass)"/>
<rect x="950" y="82" width="268" height="480" rx="36" fill="#070a18" fill-opacity=".78" stroke="#fff" stroke-opacity=".08"/>
<circle cx="1196" cy="104" r="74" fill="{ACCENT_DEEP}" opacity=".2" filter="url(#hblur)" clip-path="url(#hround)"/>
<rect x="972" y="106" width="106" height="26" rx="13" fill="{ACCENT}" fill-opacity=".18" stroke="{ACCENT}" stroke-opacity=".5"/>
<text x="985" y="124" font-family="{MONO}" font-size="11" font-weight="700" letter-spacing="1" fill="{ACCENT}">TG AI</text>
<circle cx="1166" cy="119" r="4" fill="#34d399"/><text x="1178" y="124" font-family="{MONO}" font-size="11" fill="#a7f3d0">ON</text>
<text x="972" y="176" font-family="{SANS}" font-size="22" font-weight="700" fill="{TEXT}">{bot_on}</text>
<text x="972" y="198" font-family="{MONO}" font-size="11" fill="{MUTED}">{model_pill}</text>

<rect x="972" y="222" width="132" height="42" rx="18" fill="#fff" fill-opacity=".08" stroke="#fff" stroke-opacity=".12"/>
<text x="988" y="248" font-family="{SANS}" font-size="14.5" fill="{TEXT}">{chat_in}</text>

<rect x="1038" y="276" width="164" height="42" rx="18" fill="url(#outbubble)"/>
<text x="1054" y="302" font-family="{SANS}" font-size="14.5" font-weight="600" fill="#fff">{chat_out}</text>

<rect x="972" y="330" width="170" height="38" rx="16" fill="#fff" fill-opacity=".07" stroke="#fff" stroke-opacity=".1"/>
<text x="988" y="354" font-family="{SANS}" font-size="13.5" fill="{MUTED}">{chat_in2}</text>
<rect x="972" y="372" width="196" height="24" rx="12" fill="{PINK}" fill-opacity=".14" stroke="{PINK}" stroke-opacity=".4"/>
<text x="986" y="388" font-family="{MONO}" font-size="10.5" fill="{PINK}">{chat_skip}</text>

<rect x="972" y="408" width="118" height="30" rx="15" fill="#fff" fill-opacity=".06" stroke="#fff" stroke-opacity=".12"/>
<circle cx="990" cy="423" r="3.5" fill="{ACCENT}"/><circle cx="1004" cy="423" r="3.5" fill="{ACCENT}" opacity=".7"/><circle cx="1018" cy="423" r="3.5" fill="{ACCENT}" opacity=".4"/>
<text x="1030" y="427" font-family="{SANS}" font-size="11.5" fill="{MUTED}">{typing}</text>

<rect x="972" y="470" width="230" height="48" rx="24" fill="url(#btn)"/>
<text x="1087" y="500" text-anchor="middle" font-family="{SANS}" font-size="15.5" font-weight="700" fill="#fff">{"Запустить бота" if ru else "Start the bot"}</text>
<rect x="1014" y="534" width="146" height="5" rx="2.5" fill="#fff" fill-opacity=".25"/>
</g>
</svg>'''


def divider() -> str:
    return f'''<svg xmlns="http://www.w3.org/2000/svg" width="1280" height="28" fill="none" viewBox="0 0 1280 28"><defs><linearGradient id="a" x1="120" x2="596" y1="14" y2="14" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="{ACCENT_DEEP}" stop-opacity="0"/><stop offset=".5" stop-color="{ACCENT_DEEP}" stop-opacity=".75"/><stop offset="1" stop-color="{ACCENT_DEEP}" stop-opacity="0"/></linearGradient><linearGradient id="b" x1="684" x2="1160" y1="14" y2="14" gradientUnits="userSpaceOnUse"><stop offset="0" stop-color="{PINK}" stop-opacity="0"/><stop offset=".5" stop-color="{PINK}" stop-opacity=".75"/><stop offset="1" stop-color="{PINK}" stop-opacity="0"/></linearGradient></defs><rect width="476" height="1.5" x="120" y="13.25" fill="url(#a)" rx=".75"/><rect width="476" height="1.5" x="684" y="13.25" fill="url(#b)" rx=".75"/><circle cx="640" cy="14" r="4" fill="{ACCENT}" fill-opacity=".9"/><circle cx="640" cy="14" r="12" stroke="{ACCENT}" stroke-opacity=".35"/></svg>'''


if __name__ == "__main__":
    for lang in ("en", "ru"):
        (ASSETS / f"hero-{lang}.svg").write_text(hero(lang), encoding="utf-8")
    (ASSETS / "divider.svg").write_text(divider(), encoding="utf-8")
    print("Generated assets:", sorted(p.name for p in ASSETS.iterdir()))
