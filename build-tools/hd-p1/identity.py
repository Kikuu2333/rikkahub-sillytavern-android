"""Override only display strings in the dedicated CI release source set."""
import os
from pathlib import Path
import xml.etree.ElementTree as ET

root = Path("app/build/hd-p1/res")
env = os.environ
marker = (
    "HD-4F.3-F15A-D02-R1 Release %1$s (%2$s)\\n"
    f"Source {env['SOURCE_SHA']}\\nBuild {env['GITHUB_SHA']}\\n{env['BUILD_UTC']}"
)
for folder in Path("app/src/main/res").glob("values*"):
    keys = {element.get("name") for file in folder.glob("*.xml")
            for element in ET.parse(file).getroot() if element.tag == "string"}
    data = ET.Element("resources")
    for name, value in (("app_name", env["EXPECTED_LABEL"]), ("about_page_custom_build", marker)):
        if name in keys or folder.name == "values":
            ET.SubElement(data, "string", name=name).text = value
    if len(data):
        dest = root / folder.name
        dest.mkdir(parents=True, exist_ok=True)
        ET.ElementTree(data).write(dest / "hd_p1.xml", encoding="utf-8")
