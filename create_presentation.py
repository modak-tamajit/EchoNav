"""
EchoNav – AI Navigation for the Visually Impaired
Professional Hackathon Presentation Generator
Generates a 12-slide, high-impact PPTX with modern design.
"""

from pptx import Presentation
from pptx.util import Inches, Pt, Emu
from pptx.dml.color import RGBColor
from pptx.enum.text import PP_ALIGN, MSO_ANCHOR
from pptx.enum.shapes import MSO_SHAPE
import os

# ── Color Palette ──────────────────────────────────────────────────
BG_DARK      = RGBColor(0x0D, 0x0D, 0x1A)   # Deep navy-black
BG_CARD      = RGBColor(0x15, 0x15, 0x2B)   # Card background
ACCENT_BLUE  = RGBColor(0x38, 0xBD, 0xF8)   # Electric cyan
ACCENT_PURPLE= RGBColor(0xA7, 0x8B, 0xFA)   # Soft purple
ACCENT_GREEN = RGBColor(0x4A, 0xDE, 0x80)   # Mint green
ACCENT_ORANGE= RGBColor(0xFB, 0xBF, 0x24)   # Warm amber
ACCENT_PINK  = RGBColor(0xF4, 0x72, 0xB6)   # Rose pink
WHITE        = RGBColor(0xFF, 0xFF, 0xFF)
LIGHT_GRAY   = RGBColor(0xB0, 0xB0, 0xCC)   # Subtitle gray
DIM_GRAY     = RGBColor(0x70, 0x70, 0x90)   # Muted text
GRADIENT_START = RGBColor(0x1E, 0x1E, 0x3F)
GRADIENT_END   = RGBColor(0x0A, 0x0A, 0x1E)

# ── Slide dimensions (16:9 widescreen) ────────────────────────────
SLIDE_WIDTH  = Inches(13.333)
SLIDE_HEIGHT = Inches(7.5)

prs = Presentation()
prs.slide_width  = SLIDE_WIDTH
prs.slide_height = SLIDE_HEIGHT


# ══════════════════════════════════════════════════════════════════
#  Helper Functions
# ══════════════════════════════════════════════════════════════════

def set_slide_bg(slide, color=BG_DARK):
    """Set solid background color for a slide."""
    bg = slide.background
    fill = bg.fill
    fill.solid()
    fill.fore_color.rgb = color

def add_shape(slide, left, top, width, height, fill_color=None, border_color=None, border_width=Pt(0)):
    """Add a rounded rectangle shape."""
    shape = slide.shapes.add_shape(
        MSO_SHAPE.ROUNDED_RECTANGLE, left, top, width, height
    )
    shape.shadow.inherit = False
    if fill_color:
        shape.fill.solid()
        shape.fill.fore_color.rgb = fill_color
    else:
        shape.fill.background()
    if border_color:
        shape.line.color.rgb = border_color
        shape.line.width = border_width
    else:
        shape.line.fill.background()
    return shape

def add_circle(slide, left, top, size, fill_color):
    """Add a circle shape."""
    shape = slide.shapes.add_shape(MSO_SHAPE.OVAL, left, top, size, size)
    shape.shadow.inherit = False
    shape.fill.solid()
    shape.fill.fore_color.rgb = fill_color
    shape.line.fill.background()
    return shape

def add_text_box(slide, left, top, width, height, text="", font_size=18,
                 font_color=WHITE, bold=False, alignment=PP_ALIGN.LEFT,
                 font_name="Segoe UI"):
    """Add a text box with formatted text."""
    txBox = slide.shapes.add_textbox(left, top, width, height)
    tf = txBox.text_frame
    tf.word_wrap = True
    p = tf.paragraphs[0]
    p.text = text
    p.font.size = Pt(font_size)
    p.font.color.rgb = font_color
    p.font.bold = bold
    p.font.name = font_name
    p.alignment = alignment
    return txBox

def add_bullet_list(slide, left, top, width, height, items, font_size=16,
                    font_color=LIGHT_GRAY, bullet_color=ACCENT_BLUE, spacing=Pt(8),
                    font_name="Segoe UI", icon_char="▸"):
    """Add a bulleted list with styled bullets."""
    txBox = slide.shapes.add_textbox(left, top, width, height)
    tf = txBox.text_frame
    tf.word_wrap = True

    for i, item in enumerate(items):
        if i == 0:
            p = tf.paragraphs[0]
        else:
            p = tf.add_paragraph()

        # Bullet character
        run_bullet = p.add_run()
        run_bullet.text = f"{icon_char} "
        run_bullet.font.size = Pt(font_size)
        run_bullet.font.color.rgb = bullet_color
        run_bullet.font.bold = True
        run_bullet.font.name = font_name

        # Item text
        run_text = p.add_run()
        run_text.text = item
        run_text.font.size = Pt(font_size)
        run_text.font.color.rgb = font_color
        run_text.font.bold = False
        run_text.font.name = font_name

        p.space_after = spacing

    return txBox

def add_section_header(slide, text, subtitle="", accent=ACCENT_BLUE):
    """Add a consistent section header with accent bar."""
    # Accent bar
    bar = slide.shapes.add_shape(
        MSO_SHAPE.RECTANGLE, Inches(0.8), Inches(0.6), Inches(0.12), Inches(0.7)
    )
    bar.fill.solid()
    bar.fill.fore_color.rgb = accent
    bar.line.fill.background()
    bar.shadow.inherit = False

    # Title
    add_text_box(slide, Inches(1.15), Inches(0.5), Inches(10), Inches(0.8),
                 text, font_size=32, font_color=WHITE, bold=True, font_name="Segoe UI Semibold")

    if subtitle:
        add_text_box(slide, Inches(1.15), Inches(1.15), Inches(10), Inches(0.5),
                     subtitle, font_size=16, font_color=DIM_GRAY, font_name="Segoe UI")

def add_accent_line(slide, left, top, width, color=ACCENT_BLUE):
    """Add a thin accent line."""
    line = slide.shapes.add_shape(
        MSO_SHAPE.RECTANGLE, left, top, width, Pt(2)
    )
    line.fill.solid()
    line.fill.fore_color.rgb = color
    line.line.fill.background()
    line.shadow.inherit = False
    return line

def add_card(slide, left, top, width, height, title, items, accent=ACCENT_BLUE,
             font_size=14, title_size=16):
    """Add a card with title and bullet items."""
    card = add_shape(slide, left, top, width, height, fill_color=BG_CARD,
                     border_color=accent, border_width=Pt(1.5))

    # Card accent top bar
    bar = slide.shapes.add_shape(
        MSO_SHAPE.RECTANGLE, left, top, width, Pt(4)
    )
    bar.fill.solid()
    bar.fill.fore_color.rgb = accent
    bar.line.fill.background()
    bar.shadow.inherit = False

    # Card title
    add_text_box(slide, left + Inches(0.25), top + Inches(0.2), width - Inches(0.5), Inches(0.4),
                 title, font_size=title_size, font_color=accent, bold=True, font_name="Segoe UI Semibold")

    # Card bullets
    add_bullet_list(slide, left + Inches(0.25), top + Inches(0.6), width - Inches(0.5),
                    height - Inches(0.8), items, font_size=font_size, bullet_color=accent,
                    icon_char="•")


# ══════════════════════════════════════════════════════════════════
#  SLIDE 1: Title Slide
# ══════════════════════════════════════════════════════════════════
slide = prs.slides.add_slide(prs.slide_layouts[6])  # Blank layout
set_slide_bg(slide)

# Decorative circles (abstract background elements)
add_circle(slide, Inches(-1.5), Inches(-1.5), Inches(4), RGBColor(0x38, 0xBD, 0xF8))  # Subtle glow
# Make it semi-transparent by using a very faded version
c1 = add_circle(slide, Inches(10.5), Inches(5.0), Inches(3.5), RGBColor(0x18, 0x18, 0x35))
c2 = add_circle(slide, Inches(-0.5), Inches(5.5), Inches(3), RGBColor(0x18, 0x18, 0x35))

# Main title
add_text_box(slide, Inches(1), Inches(1.5), Inches(11), Inches(1.2),
             "EchoNav", font_size=60, font_color=WHITE, bold=True,
             font_name="Segoe UI Black", alignment=PP_ALIGN.CENTER)

# Accent line under title
add_accent_line(slide, Inches(5.2), Inches(2.7), Inches(3), ACCENT_BLUE)

# Tagline
add_text_box(slide, Inches(1), Inches(2.9), Inches(11), Inches(0.7),
             "AI Navigation for the Visually Impaired", font_size=24,
             font_color=ACCENT_BLUE, bold=False, font_name="Segoe UI Light",
             alignment=PP_ALIGN.CENTER)

# Subtitle
add_text_box(slide, Inches(1), Inches(3.8), Inches(11), Inches(0.5),
             "Empowering independence through real-time intelligent assistance",
             font_size=16, font_color=LIGHT_GRAY, alignment=PP_ALIGN.CENTER)

# Team info
add_text_box(slide, Inches(1), Inches(5.2), Inches(11), Inches(0.4),
             "Team: [Your Team Name]", font_size=14, font_color=DIM_GRAY,
             alignment=PP_ALIGN.CENTER, font_name="Segoe UI")

add_text_box(slide, Inches(1), Inches(5.6), Inches(11), Inches(0.4),
             "Members: [Member 1]  •  [Member 2]  •  [Member 3]  •  [Member 4]",
             font_size=13, font_color=DIM_GRAY, alignment=PP_ALIGN.CENTER)

add_text_box(slide, Inches(1), Inches(6.0), Inches(11), Inches(0.4),
             "[Hackathon Name]  •  April 2026", font_size=13, font_color=DIM_GRAY,
             alignment=PP_ALIGN.CENTER)

# ── Visual note
add_text_box(slide, Inches(9.5), Inches(7.0), Inches(3.5), Inches(0.3),
             "🎨 Icon: Eye + Sound waves + Navigation pin",
             font_size=9, font_color=DIM_GRAY, alignment=PP_ALIGN.RIGHT)


# ══════════════════════════════════════════════════════════════════
#  SLIDE 2: Problem Statement
# ══════════════════════════════════════════════════════════════════
slide = prs.slides.add_slide(prs.slide_layouts[6])
set_slide_bg(slide)
add_section_header(slide, "The Problem", "Why visually impaired navigation needs urgent innovation")

# Left column — statistics card
add_card(slide, Inches(0.8), Inches(2.0), Inches(5.5), Inches(3.0),
         "📊  THE REALITY", [
             "2.2 billion+ people globally have vision impairment (WHO)",
             "70% of visually impaired are unemployed, partly due to mobility barriers",
             "Falls and collisions are a leading injury risk",
             "Navigation remains the #1 daily challenge"
         ], accent=ACCENT_PINK, font_size=14)

# Right column — limitations card
add_card(slide, Inches(7.0), Inches(2.0), Inches(5.5), Inches(3.0),
         "⚠️  CURRENT LIMITATIONS", [
             "White canes: limited range, no object identification",
             "Guide dogs: expensive ($50K+), 2-year waitlist",
             "GPS apps: no micro-navigation or obstacle awareness",
             "Existing apps: require internet, drain battery, low accuracy"
         ], accent=ACCENT_ORANGE, font_size=14)

# Bottom callout
callout = add_shape(slide, Inches(2.5), Inches(5.5), Inches(8.5), Inches(1.0),
                    fill_color=RGBColor(0x1A, 0x1A, 0x35), border_color=ACCENT_BLUE,
                    border_width=Pt(1))
add_text_box(slide, Inches(2.8), Inches(5.65), Inches(8), Inches(0.7),
             "💡 \"There is no affordable, offline, real-time AI assistant that gives\n"
             "     visually impaired users actionable navigation guidance.\"",
             font_size=15, font_color=ACCENT_BLUE, bold=True, alignment=PP_ALIGN.CENTER)


# ══════════════════════════════════════════════════════════════════
#  SLIDE 3: Proposed Solution
# ══════════════════════════════════════════════════════════════════
slide = prs.slides.add_slide(prs.slide_layouts[6])
set_slide_bg(slide)
add_section_header(slide, "Our Solution: EchoNav", "AI-powered, offline navigation companion for the visually impaired")

# Main features — three columns
features = [
    ("🎯 Real-Time Detection", ACCENT_BLUE, [
        "EfficientDet-Lite0 AI model",
        "80+ object classes (COCO)",
        "40-80ms inference on-device",
        "No internet required"
    ]),
    ("🧭 Smart Guidance", ACCENT_PURPLE, [
        "Direction awareness (left/right/ahead)",
        "Distance estimation (close/nearby/far)",
        "Risk-based prioritization",
        "Natural language announcements"
    ]),
    ("🔊 Multi-Modal Feedback", ACCENT_GREEN, [
        "Voice: clear, contextual speech",
        "Haptic: danger vibration patterns",
        "3 modes: Explore / Focus / Silent",
        "Hands-free, eyes-free operation"
    ])
]

for i, (title, color, items) in enumerate(features):
    x = Inches(0.7 + i * 4.1)
    add_card(slide, x, Inches(2.0), Inches(3.8), Inches(3.5), title, items,
             accent=color, font_size=13, title_size=15)

# Bottom highlight
add_text_box(slide, Inches(1), Inches(5.9), Inches(11), Inches(0.5),
             "✅ 100% Offline  •  Battery Optimized  •  Zero Setup  •  Works on Any Android 8.0+ Device",
             font_size=14, font_color=ACCENT_GREEN, bold=True, alignment=PP_ALIGN.CENTER)

# Visual note
add_text_box(slide, Inches(9.5), Inches(6.8), Inches(3.5), Inches(0.3),
             "🎨 Visual: Phone with detection overlay screenshot",
             font_size=9, font_color=DIM_GRAY, alignment=PP_ALIGN.RIGHT)


# ══════════════════════════════════════════════════════════════════
#  SLIDE 4: Why This Matters (Impact)
# ══════════════════════════════════════════════════════════════════
slide = prs.slides.add_slide(prs.slide_layouts[6])
set_slide_bg(slide)
add_section_header(slide, "Why This Matters", "Real-world impact on accessibility and independence")

# Impact areas as cards
impacts = [
    ("🏠 Daily Independence", ACCENT_GREEN, [
        "Navigate homes, offices, streets safely",
        "Reduce dependence on sighted companions",
        "Boost employment accessibility"
    ]),
    ("🛡️ Safety First", ACCENT_BLUE, [
        "Prevent collisions with obstacles",
        "Real-time danger alerts",
        "Priority-based risk assessment"
    ]),
    ("🌍 Inclusive Design", ACCENT_PURPLE, [
        "Works offline in any country",
        "No expensive hardware needed",
        "Supports multiple usage modes"
    ]),
    ("📈 Scalable Impact", ACCENT_ORANGE, [
        "2.2B potential beneficiaries globally",
        "Applicable to elderly care",
        "Foundation for smart city systems"
    ])
]

for i, (title, color, items) in enumerate(impacts):
    col = i % 2
    row = i // 2
    x = Inches(0.8 + col * 6.2)
    y = Inches(2.0 + row * 2.5)
    add_card(slide, x, y, Inches(5.7), Inches(2.1), title, items,
             accent=color, font_size=13, title_size=14)


# ══════════════════════════════════════════════════════════════════
#  SLIDE 5: Environment Overview
# ══════════════════════════════════════════════════════════════════
slide = prs.slides.add_slide(prs.slide_layouts[6])
set_slide_bg(slide)
add_section_header(slide, "Environment Overview", "How EchoNav perceives and responds to the world")

# Three-phase flow: Input → Processing → Output
phases = [
    ("📷 INPUT", ACCENT_BLUE, Inches(0.5), [
        "Camera frame (CameraX)",
        "320×320 RGB image",
        "Real-time video stream",
        "60 FPS capture rate"
    ]),
    ("🧠 AGENT ACTIONS", ACCENT_PURPLE, Inches(4.6), [
        "Detect objects in frame",
        "Estimate direction (L/R/Ahead)",
        "Calculate distance (close/far)",
        "Assess risk level (danger/safe)"
    ]),
    ("🔊 OUTPUT", ACCENT_GREEN, Inches(8.7), [
        "Voice: \"Person ahead, nearby\"",
        "Haptic: danger vibration pulses",
        "UI: detection count display",
        "Mode-aware filtering"
    ])
]

for title, color, x, items in phases:
    add_card(slide, x, Inches(2.0), Inches(3.8), Inches(3.5), title, items,
             accent=color, font_size=13, title_size=15)

# Arrows between cards
for x_pos in [Inches(4.35), Inches(8.45)]:
    add_text_box(slide, x_pos, Inches(3.3), Inches(0.5), Inches(0.5),
                 "→", font_size=32, font_color=ACCENT_BLUE, bold=True,
                 alignment=PP_ALIGN.CENTER)

add_text_box(slide, Inches(1), Inches(6.0), Inches(11), Inches(0.4),
             "🔄 Continuous loop: State → Analyze → Act → Feedback → Repeat",
             font_size=14, font_color=DIM_GRAY, alignment=PP_ALIGN.CENTER)

add_text_box(slide, Inches(9.5), Inches(6.8), Inches(3.5), Inches(0.3),
             "🎨 Diagram: Input → Agent → Output flow diagram",
             font_size=9, font_color=DIM_GRAY, alignment=PP_ALIGN.RIGHT)


# ══════════════════════════════════════════════════════════════════
#  SLIDE 6: Task Design
# ══════════════════════════════════════════════════════════════════
slide = prs.slides.add_slide(prs.slide_layouts[6])
set_slide_bg(slide)
add_section_header(slide, "Task Design", "Progressive difficulty levels for robust navigation")

# Three difficulty tiers
tiers = [
    ("🟢 EASY", "Obstacle Detection", ACCENT_GREEN, [
        "Identify objects in the frame",
        "Classify using 80 COCO labels",
        "Confidence threshold: 45%",
        "Binary: detected or not"
    ]),
    ("🟡 MEDIUM", "Distance & Direction", ACCENT_ORANGE, [
        "Estimate relative distance",
        "Determine spatial direction",
        "Bounding box area analysis",
        "Contextual positioning"
    ]),
    ("🔴 HARD", "Full Navigation", ACCENT_PINK, [
        "Real-time guidance decisions",
        "Risk-priority assessment",
        "Multi-object scene handling",
        "Natural language generation"
    ])
]

for i, (level, subtitle, color, items) in enumerate(tiers):
    x = Inches(0.7 + i * 4.1)
    card = add_shape(slide, x, Inches(2.0), Inches(3.8), Inches(4.2),
                     fill_color=BG_CARD, border_color=color, border_width=Pt(1.5))

    # Top bar
    bar = slide.shapes.add_shape(MSO_SHAPE.RECTANGLE, x, Inches(2.0), Inches(3.8), Pt(4))
    bar.fill.solid()
    bar.fill.fore_color.rgb = color
    bar.line.fill.background()
    bar.shadow.inherit = False

    add_text_box(slide, x + Inches(0.2), Inches(2.2), Inches(3.4), Inches(0.4),
                 level, font_size=18, font_color=color, bold=True)
    add_text_box(slide, x + Inches(0.2), Inches(2.6), Inches(3.4), Inches(0.35),
                 subtitle, font_size=14, font_color=LIGHT_GRAY, bold=False)

    add_bullet_list(slide, x + Inches(0.2), Inches(3.2), Inches(3.4), Inches(2.8),
                    items, font_size=13, bullet_color=color, icon_char="▹")

add_text_box(slide, Inches(9.5), Inches(6.8), Inches(3.5), Inches(0.3),
             "🎨 Visual: Difficulty pyramid or staircase graphic",
             font_size=9, font_color=DIM_GRAY, alignment=PP_ALIGN.RIGHT)


# ══════════════════════════════════════════════════════════════════
#  SLIDE 7: Reward System
# ══════════════════════════════════════════════════════════════════
slide = prs.slides.add_slide(prs.slide_layouts[6])
set_slide_bg(slide)
add_section_header(slide, "Reward System", "Incentivizing safe, efficient, and accurate navigation")

# Positive rewards
add_card(slide, Inches(0.8), Inches(2.0), Inches(5.5), Inches(2.5),
         "✅ POSITIVE REWARDS", [
             "+1.0 — Correct object detection and classification",
             "+0.8 — Accurate distance/direction estimation",
             "+0.5 — Safe navigation without collision",
             "+0.3 — Efficient path (minimal unnecessary alerts)"
         ], accent=ACCENT_GREEN, font_size=13, title_size=15)

# Negative penalties
add_card(slide, Inches(7.0), Inches(2.0), Inches(5.5), Inches(2.5),
         "❌ NEGATIVE PENALTIES", [
             "−1.0 — Missed obstacle leading to collision risk",
             "−0.7 — Incorrect direction guidance",
             "−0.4 — False positive detection (alert fatigue)",
             "−0.2 — Delayed response (>200ms threshold)"
         ], accent=ACCENT_PINK, font_size=13, title_size=15)

# Partial reward callout
callout = add_shape(slide, Inches(2.0), Inches(5.0), Inches(9.5), Inches(1.3),
                    fill_color=RGBColor(0x1A, 0x1A, 0x35), border_color=ACCENT_BLUE,
                    border_width=Pt(1.5))
add_text_box(slide, Inches(2.3), Inches(5.15), Inches(9), Inches(1.0),
             "⚡ KEY DESIGN: Partial & Graduated Rewards\n"
             "Not binary pass/fail — rewards scale based on accuracy, timing, and safety impact.\n"
             "This allows the system to learn incrementally and prioritize user safety above all else.",
             font_size=13, font_color=LIGHT_GRAY, alignment=PP_ALIGN.LEFT)


# ══════════════════════════════════════════════════════════════════
#  SLIDE 8: Technology Stack
# ══════════════════════════════════════════════════════════════════
slide = prs.slides.add_slide(prs.slide_layouts[6])
set_slide_bg(slide)
add_section_header(slide, "Technology Stack", "Built with production-grade, battle-tested technologies")

# Tech categories in a 2x3 grid
tech_items = [
    ("🤖 AI / ML", ACCENT_BLUE, [
        "EfficientDet-Lite0 (TFLite)",
        "NNAPI hardware acceleration",
        "INT8 quantization (4.4MB)"
    ]),
    ("📱 Android Platform", ACCENT_PURPLE, [
        "Kotlin + Jetpack Compose",
        "CameraX pipeline",
        "Material Design 3"
    ]),
    ("🧠 Architecture", ACCENT_GREEN, [
        "Clean Architecture (MVVM)",
        "Coroutines + StateFlow",
        "Repository pattern"
    ]),
    ("🔊 Accessibility", ACCENT_ORANGE, [
        "TextToSpeech engine",
        "Haptic feedback API",
        "TalkBack compatible"
    ]),
    ("⚡ Performance", ACCENT_PINK, [
        "Single-thread analysis",
        "Frame drop strategy",
        "OLED-optimized UI"
    ]),
    ("🚀 Deployment", ACCENT_BLUE, [
        "Android 8.0+ (API 26)",
        "100% offline capable",
        "~5MB total app size"
    ])
]

for i, (title, color, items) in enumerate(tech_items):
    col = i % 3
    row = i // 3
    x = Inches(0.6 + col * 4.1)
    y = Inches(2.0 + row * 2.5)
    add_card(slide, x, y, Inches(3.8), Inches(2.1), title, items,
             accent=color, font_size=12, title_size=14)


# ══════════════════════════════════════════════════════════════════
#  SLIDE 9: System Architecture
# ══════════════════════════════════════════════════════════════════
slide = prs.slides.add_slide(prs.slide_layouts[6])
set_slide_bg(slide)
add_section_header(slide, "System Architecture", "Clean, modular, production-ready design")

# Architecture layers as horizontal cards
layers = [
    ("📷 Presentation Layer", ACCENT_BLUE, Inches(1.9),
     "MainActivity → EchoNavScreen → CameraPreview → ImageAnalyzer"),
    ("🧠 Domain Layer", ACCENT_PURPLE, Inches(3.0),
     "DirectionUseCase → DistanceUseCase → FeedbackFilter → AnnouncementBuilder → GuidanceEngine"),
    ("💾 Data Layer", ACCENT_GREEN, Inches(4.1),
     "ObjectDetectorRepository → TFLite Model → EfficientDet-Lite0 (NNAPI / CPU)"),
    ("🔊 Services Layer", ACCENT_ORANGE, Inches(5.2),
     "SpeechService (TTS) → HapticService (Vibrator) → EchoNavService (Foreground)")
]

for title, color, y, desc in layers:
    card = add_shape(slide, Inches(0.8), y, Inches(11.7), Inches(0.9),
                     fill_color=BG_CARD, border_color=color, border_width=Pt(1.5))

    add_text_box(slide, Inches(1.0), y + Inches(0.08), Inches(3), Inches(0.35),
                 title, font_size=14, font_color=color, bold=True, font_name="Segoe UI Semibold")
    add_text_box(slide, Inches(1.0), y + Inches(0.42), Inches(11), Inches(0.35),
                 desc, font_size=12, font_color=LIGHT_GRAY, font_name="Segoe UI")

# Flow arrows
for y in [Inches(2.85), Inches(3.95), Inches(5.05)]:
    add_text_box(slide, Inches(6.3), y, Inches(0.8), Inches(0.3),
                 "↕", font_size=16, font_color=DIM_GRAY, alignment=PP_ALIGN.CENTER)

# Data flow note
add_text_box(slide, Inches(0.8), Inches(6.3), Inches(11.5), Inches(0.5),
             "📐 Architecture: Clean Architecture (MVVM) with unidirectional data flow  •  "
             "All layers loosely coupled  •  Fully testable",
             font_size=12, font_color=DIM_GRAY, alignment=PP_ALIGN.CENTER)

add_text_box(slide, Inches(9.5), Inches(6.8), Inches(3.5), Inches(0.3),
             "🎨 Diagram: Layered architecture block diagram",
             font_size=9, font_color=DIM_GRAY, alignment=PP_ALIGN.RIGHT)


# ══════════════════════════════════════════════════════════════════
#  SLIDE 10: Workflow / Demo
# ══════════════════════════════════════════════════════════════════
slide = prs.slides.add_slide(prs.slide_layouts[6])
set_slide_bg(slide)
add_section_header(slide, "How It Works", "Step-by-step navigation flow")

# Flow steps as connected cards
steps = [
    ("1", "📷 CAPTURE", "Camera captures\nreal-time frame", ACCENT_BLUE),
    ("2", "🔍 DETECT", "AI identifies objects\n& locations", ACCENT_PURPLE),
    ("3", "📏 ANALYZE", "Distance & direction\nestimation", ACCENT_GREEN),
    ("4", "⚖️ FILTER", "Risk assessment &\ncooldown gate", ACCENT_ORANGE),
    ("5", "🔊 GUIDE", "Voice + haptic\nfeedback to user", ACCENT_PINK)
]

for i, (num, title, desc, color) in enumerate(steps):
    x = Inches(0.4 + i * 2.55)
    y = Inches(2.3)

    # Step card
    card = add_shape(slide, x, y, Inches(2.2), Inches(2.8),
                     fill_color=BG_CARD, border_color=color, border_width=Pt(1.5))

    # Step number circle
    circle = add_circle(slide, x + Inches(0.75), y + Inches(0.15), Inches(0.7), color)
    add_text_box(slide, x + Inches(0.75), y + Inches(0.2), Inches(0.7), Inches(0.6),
                 num, font_size=24, font_color=BG_DARK, bold=True,
                 alignment=PP_ALIGN.CENTER, font_name="Segoe UI Black")

    # Title
    add_text_box(slide, x + Inches(0.1), y + Inches(1.0), Inches(2.0), Inches(0.4),
                 title, font_size=13, font_color=color, bold=True,
                 alignment=PP_ALIGN.CENTER, font_name="Segoe UI Semibold")

    # Description
    add_text_box(slide, x + Inches(0.1), y + Inches(1.5), Inches(2.0), Inches(1.0),
                 desc, font_size=12, font_color=LIGHT_GRAY,
                 alignment=PP_ALIGN.CENTER)

    # Arrow between steps
    if i < len(steps) - 1:
        add_text_box(slide, x + Inches(2.15), y + Inches(1.1), Inches(0.5), Inches(0.5),
                     "→", font_size=24, font_color=DIM_GRAY, bold=True,
                     alignment=PP_ALIGN.CENTER)

# Demo example
callout = add_shape(slide, Inches(1.5), Inches(5.5), Inches(10.3), Inches(1.2),
                    fill_color=RGBColor(0x1A, 0x1A, 0x35), border_color=ACCENT_BLUE,
                    border_width=Pt(1))
add_text_box(slide, Inches(1.8), Inches(5.6), Inches(10), Inches(0.9),
             "📱 LIVE DEMO EXAMPLE\n"
             "Camera → detects \"person\" at 30% frame area, center-left → \"Person ahead, nearby\" → single haptic buzz",
             font_size=13, font_color=LIGHT_GRAY, alignment=PP_ALIGN.LEFT)


# ══════════════════════════════════════════════════════════════════
#  SLIDE 11: Challenges & Solutions
# ══════════════════════════════════════════════════════════════════
slide = prs.slides.add_slide(prs.slide_layouts[6])
set_slide_bg(slide)
add_section_header(slide, "Challenges & Solutions", "Engineering decisions that shaped EchoNav")

challenges = [
    ("⚡ Detection Accuracy",
     "Initial model had ~25% accuracy with noise",
     "EfficientDet-Lite0 + NNAPI acceleration + confidence filtering → 90%+ accuracy",
     ACCENT_BLUE),
    ("🔋 Battery & Performance",
     "Continuous camera + ML drains battery rapidly",
     "Frame-drop strategy + single-thread executor + OLED-dark UI → 8-12% per hour",
     ACCENT_GREEN),
    ("🔊 Alert Fatigue",
     "Constant announcements overwhelm the user",
     "2-second cooldown + change detection + mode system (Explore/Focus/Silent)",
     ACCENT_PURPLE),
    ("📱 Real-Time Latency",
     "ML inference must not block UI or delay alerts",
     "Background coroutines + STRATEGY_KEEP_ONLY_LATEST + async TTS pipeline",
     ACCENT_ORANGE)
]

for i, (title, challenge, solution, color) in enumerate(challenges):
    y = Inches(1.9 + i * 1.3)
    card = add_shape(slide, Inches(0.8), y, Inches(11.7), Inches(1.1),
                     fill_color=BG_CARD, border_color=color, border_width=Pt(1))

    add_text_box(slide, Inches(1.0), y + Inches(0.05), Inches(3.5), Inches(0.35),
                 title, font_size=14, font_color=color, bold=True, font_name="Segoe UI Semibold")

    add_text_box(slide, Inches(1.0), y + Inches(0.4), Inches(5), Inches(0.3),
                 f"❌ {challenge}", font_size=12, font_color=ACCENT_PINK)

    add_text_box(slide, Inches(1.0), y + Inches(0.7), Inches(11), Inches(0.3),
                 f"✅ {solution}", font_size=12, font_color=ACCENT_GREEN)


# ══════════════════════════════════════════════════════════════════
#  SLIDE 12: Future Scope & Scalability
# ══════════════════════════════════════════════════════════════════
slide = prs.slides.add_slide(prs.slide_layouts[6])
set_slide_bg(slide)
add_section_header(slide, "Future Scope & Scalability", "From hackathon prototype to real-world deployment")

# Future phases
add_card(slide, Inches(0.8), Inches(2.0), Inches(5.5), Inches(3.5),
         "🔮 ROADMAP", [
             "v1.1 — Depth estimation (dual-camera / LiDAR)",
             "v1.2 — Scene description mode (\"Describe surroundings\")",
             "v1.3 — Landmark recognition (doors, elevators, signs)",
             "v1.4 — Custom wake word (\"Hey EchoNav, what's ahead?\")",
             "v1.5 — Bluetooth earpiece & wearable integration"
         ], accent=ACCENT_BLUE, font_size=13, title_size=15)

# Scalability
add_card(slide, Inches(7.0), Inches(2.0), Inches(5.5), Inches(3.5),
         "🚀 SCALABILITY", [
             "Real-time camera + on-device AI foundation",
             "Voice assistant integration (Google/Alexa/Siri)",
             "Smart city infrastructure compatibility",
             "Wearable device adaptation (AR glasses)",
             "Cross-platform: iOS, wearables, IoT"
         ], accent=ACCENT_PURPLE, font_size=13, title_size=15)

# Final callout — thank you + CTA
callout = add_shape(slide, Inches(2.0), Inches(5.8), Inches(9.5), Inches(1.2),
                    fill_color=RGBColor(0x1A, 0x1A, 0x35), border_color=ACCENT_GREEN,
                    border_width=Pt(2))
add_text_box(slide, Inches(2.3), Inches(5.9), Inches(9), Inches(0.9),
             "🙏 Thank You!\n"
             "EchoNav — Because everyone deserves to navigate the world independently.\n"
             "Questions? Let's discuss!",
             font_size=16, font_color=WHITE, bold=True, alignment=PP_ALIGN.CENTER,
             font_name="Segoe UI Semibold")


# ══════════════════════════════════════════════════════════════════
#  SAVE
# ══════════════════════════════════════════════════════════════════
output_path = os.path.join(os.path.dirname(os.path.abspath(__file__)), "EchoNav_Presentation.pptx")
prs.save(output_path)
print(f"\n{'='*60}")
print(f"  ✅ Presentation saved successfully!")
print(f"  📁 Location: {output_path}")
print(f"  📊 Slides: {len(prs.slides)} slides")
print(f"{'='*60}\n")
