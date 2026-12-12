from pathlib import Path
import tempfile
import unittest
import xml.etree.ElementTree as ET

from prepare_integration_tests import prepare


class IntegrationSettingsTest(unittest.TestCase):
    def test_isolated_limits_preserve_agent_dependencies_and_test_sources(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            for module in ('editor', 'integration-demos'):
                path = root / module
                (path / 'src/test/java').mkdir(parents=True)
                (path / 'src/test/java/Contract.java').write_text('unchanged assertions')
                (path / 'pom.xml').write_text('''<project xmlns="http://maven.apache.org/POM/4.0.0">
                  <version>1</version><dependencies><dependency><artifactId>example</artifactId></dependency></dependencies>
                  <build><plugins><plugin><artifactId>maven-surefire-plugin</artifactId><configuration>
                  <forkCount>4</forkCount><reuseForks>true</reuseForks>
                  <argLine>@{argLine} -Djava.io.tmpdir=${project.build.directory}</argLine>
                  <systemPropertyVariables><glass.platform>Monocle</glass.platform></systemPropertyVariables>
                  </configuration></plugin></plugins></build></project>''')
            prepare(root)
            once = [(root / module / 'pom.xml').read_bytes() for module in ('editor', 'integration-demos')]
            prepare(root)
            for module, expected in zip(('editor', 'integration-demos'), once):
                path = root / module
                self.assertEqual(expected, (path / 'pom.xml').read_bytes())
                tree = ET.parse(path / 'pom.xml')
                self.assertEqual('1', tree.findtext('{*}version'))
                self.assertEqual('example', tree.findtext('.//{*}dependency/{*}artifactId'))
                config = tree.find('.//{*}configuration')
                self.assertEqual('1', config.findtext('{*}forkCount'))
                self.assertEqual('false', config.findtext('{*}reuseForks'))
                self.assertIn('@{argLine}', config.findtext('{*}argLine'))
                self.assertIn('-Xmx768m', config.findtext('{*}argLine'))
                self.assertIn('${surefire.forkNumber}', config.findtext('{*}systemPropertyVariables/{*}javafx.cachedir'))
                self.assertEqual('Monocle', config.findtext('{*}systemPropertyVariables/{*}glass.platform'))
                self.assertEqual('unchanged assertions', (path / 'src/test/java/Contract.java').read_text())
