"""Import and load the integration on the household's Home Assistant (Dockerfile.test says why this is not pytest)."""

import importlib
import json
import pathlib

import homeassistant.const as const

root = pathlib.Path("custom_components/jellystructure")
manifest = json.loads((root / "manifest.json").read_text())
assert manifest["domain"] == "jellystructure" and manifest["iot_class"] == "local_push"
assert manifest["config_flow"] is True and manifest["integration_type"] == "service" and manifest["requirements"] == []

for module in ("const", "client", "entity", "sensor", "binary_sensor", "config_flow", "diagnostics"):
    importlib.import_module(f"custom_components.jellystructure.{module}")

strings = json.loads((root / "strings.json").read_text())
assert strings == json.loads((root / "translations" / "en.json").read_text()), "translations/en.json drifted from strings.json"

from custom_components.jellystructure import PLATFORMS  # noqa: E402
from custom_components.jellystructure.config_flow import JellystructureConfigFlow  # noqa: E402

assert {p.value for p in PLATFORMS} == {"sensor", "binary_sensor"}
assert JellystructureConfigFlow.VERSION == 1
print(f"smoke ok on Home Assistant {const.__version__}")
