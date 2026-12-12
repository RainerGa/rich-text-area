"""Apply bounded, isolated JVM settings to the pinned public integration suite.

Test sources, assertions, coverage rules and dependencies remain unchanged.
Only Surefire execution settings are adjusted in the temporary checkout.
"""
import argparse
from pathlib import Path
import xml.etree.ElementTree as ET

NS = 'http://maven.apache.org/POM/4.0.0'
ET.register_namespace('', NS)


def prepare(root):
    changed = []
    for path in (Path(root) / 'editor/pom.xml', Path(root) / 'integration-demos/pom.xml'):
        tree = ET.parse(path)
        for plugin in tree.findall('.//{*}plugin'):
            if plugin.findtext('{*}artifactId') != 'maven-surefire-plugin':
                continue
            config = plugin.find('{*}configuration')
            if config is None:
                config = ET.SubElement(plugin, f'{{{NS}}}configuration')

            def put(parent, key, value):
                item = parent.find(f'{{*}}{key}')
                if item is None:
                    item = ET.SubElement(parent, f'{{{NS}}}{key}')
                item.text = value

            put(config, 'forkCount', '1')
            put(config, 'reuseForks', 'false')
            argument = config.findtext('{*}argLine') or '@{argLine}'
            limits = '-Xms64m -Xmx768m -XX:MaxDirectMemorySize=128m -XX:ActiveProcessorCount=2'
            if limits not in argument:
                put(config, 'argLine', argument + ' ' + limits)
            props = config.find('{*}systemPropertyVariables')
            if props is None:
                props = ET.SubElement(config, f'{{{NS}}}systemPropertyVariables')
            put(props, 'junit.jupiter.execution.parallel.enabled', 'false')
            for key, value in {
                'javafx.cachedir': '${project.build.directory}/javafx-cache-${surefire.forkNumber}',
                'java.util.prefs.userRoot': '${project.build.directory}/test-prefs-${surefire.forkNumber}',
                'rme.config.dir': '${project.build.directory}/test-config-${surefire.forkNumber}',
            }.items():
                put(props, key, value)
        tree.write(path, encoding='utf-8', xml_declaration=True)
        changed.append(path)
    return changed


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('integration', type=Path)
    args = parser.parse_args()
    for path in prepare(args.integration):
        print(path)
