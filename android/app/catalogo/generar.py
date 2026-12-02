import json
import re
from pathlib import Path


catalog_dir = Path(__file__).resolve().parent
source = catalog_dir / "resilia-catalogo-unmsm-2km.geojson"
app = catalog_dir.parent
target = app / "src/main/assets" / source.name
resolver = app / "src/main/java/com/resilia/app/data/local/CampusLocationCatalog.kt"

with source.open(encoding="utf-8") as file:
    full = json.load(file)

category_list = resolver.read_text(encoding="utf-8").split("landmarkCategories = setOf(", 1)[1].split(")", 1)[0]
categories = set(re.findall(r'"([^"]+)"', category_list))
used_properties = ("categoria", "zona", "alias", "nombre", "punto_referencia")
features = []
for feature in full["features"]:
    properties = feature["properties"]
    category = properties.get("categoria")
    if category != "campus" and (properties.get("zona") != "campus" or category not in categories):
        continue
    features.append({
        "type": "Feature",
        "properties": {key: properties[key] for key in used_properties if key in properties},
        "geometry": feature["geometry"],
    })

target.write_text(json.dumps({"type": "FeatureCollection", "features": features},
                             ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
