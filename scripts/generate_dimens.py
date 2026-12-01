#!/usr/bin/env python3
"""
Generiert responsive values-sw<N>dp/dimens.xml Dateien aus app/src/main/res/values/dimens.xml.

Verwendung:
    python scripts/generate_dimens.py

Steuerung in app/src/main/res/values/dimens.xml:
    - Block-Kommentar setzt die Standard-Kurve für alle nachfolgenden Zeilen:
      <!-- ==================== 4. Karrieren & Profile [curve=sqrt] ==================== -->
    - Zeilen-Kommentar überschreibt die Kurve für genau diese eine Zeile:
      <dimen name="screen_margin_h">8dp</dimen> <!-- [curve=linear] -->
"""

import math
import re
from pathlib import Path

BASE_WIDTH_DP = 360.0

TARGET_WIDTHS_DP = [420, 480, 540, 600, 720, 810, 900, 1080, 1200, 1440]

# Hier können jederzeit neue Kurven / Formeln ergänzt werden (ratio = target_width / 360.0)
CURVES = {
    "none": lambda ratio: 1.0,
    "ultra_flat": lambda ratio: ratio ** 0.22,
    "flat": lambda ratio: ratio ** 0.35,
    "sqrt": lambda ratio: math.sqrt(ratio),
    "medium": lambda ratio: ratio ** 0.65,
    "linear": lambda ratio: ratio,
}

CURVE_TAG_PATTERN = re.compile(r"\[curve=([a-zA-Z0-9_]+)\]")
DIMEN_LINE_PATTERN = re.compile(
    r'^(\s*<dimen\s+name="([^"]+)">)([0-9]+(?:\.[0-9]+)?)(dp|sp)(</dimen>)(.*)$'
)


def resolve_project_res_dir() -> Path:
    script_dir = Path(__file__).resolve().parent
    project_root = script_dir.parent
    res_dir = project_root / "app" / "src" / "main" / "res"
    if not res_dir.is_dir():
        raise FileNotFoundError(f"Android res-Verzeichnis nicht gefunden: {res_dir}")
    return res_dir


def format_dp_value(value: float) -> str:
    rounded = round(value, 2)
    if rounded.is_integer():
        return str(int(rounded))
    formatted = f"{rounded:.2f}".rstrip("0").rstrip(".")
    return formatted


def generate_for_width(base_lines: list[str], target_width: int) -> str:
    ratio = target_width / BASE_WIDTH_DP
    active_curve = "sqrt"
    output_lines = [
        "<?xml version=\"1.0\" encoding=\"utf-8\"?>",
        f"<!-- AUTOMATISCH GENERIERT durch scripts/generate_dimens.py (sw{target_width}dp, Basis {int(BASE_WIDTH_DP)}dp) - NICHT MANUELL BEARBEITEN -->",
    ]

    for raw_line in base_lines:
        stripped = raw_line.strip()
        if stripped.startswith("<?xml"):
            continue

        dimen_match = DIMEN_LINE_PATTERN.match(raw_line)
        if dimen_match:
            prefix, name, num_str, unit, suffix, trailing = dimen_match.groups()
            line_curve_match = CURVE_TAG_PATTERN.search(trailing)
            curve_name = line_curve_match.group(1) if line_curve_match else active_curve
            if curve_name not in CURVES:
                raise ValueError(
                    f"Unbekannte Skalierungskurve '[curve={curve_name}]' bei '{name}'. "
                    f"Verfügbar: {', '.join(CURVES.keys())}"
                )

            base_val = float(num_str)
            factor = CURVES[curve_name](ratio)
            scaled_val = format_dp_value(base_val * factor)
            output_lines.append(f"{prefix}{scaled_val}{unit}{suffix}{trailing}")
            continue

        block_curve_match = CURVE_TAG_PATTERN.search(raw_line)
        if block_curve_match:
            new_curve = block_curve_match.group(1)
            if new_curve not in CURVES:
                raise ValueError(
                    f"Unbekannte Block-Kurve '[curve={new_curve}]'. "
                    f"Verfügbar: {', '.join(CURVES.keys())}"
                )
            active_curve = new_curve

        output_lines.append(raw_line)

    return "\n".join(output_lines).rstrip() + "\n"


def main() -> None:
    res_dir = resolve_project_res_dir()
    base_dimens_file = res_dir / "values" / "dimens.xml"
    if not base_dimens_file.is_file():
        raise FileNotFoundError(f"Basis-dimens.xml nicht gefunden: {base_dimens_file}")

    base_lines = base_dimens_file.read_text(encoding="utf-8").splitlines()

    for width in TARGET_WIDTHS_DP:
        target_dir = res_dir / f"values-sw{width}dp"
        target_dir.mkdir(parents=True, exist_ok=True)
        target_file = target_dir / "dimens.xml"
        generated_xml = generate_for_width(base_lines, width)
        target_file.write_text(generated_xml, encoding="utf-8", newline="\n")

    print(
        f"Erfolgreich {len(TARGET_WIDTHS_DP)} responsive dimens.xml-Dateien generiert "
        f"({', '.join(f'sw{w}dp' for w in TARGET_WIDTHS_DP)})."
    )


if __name__ == "__main__":
    main()
