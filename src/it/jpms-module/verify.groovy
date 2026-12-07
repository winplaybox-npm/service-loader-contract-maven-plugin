def json = new File(basedir, 'target/service-loader-contract/report.json').text
assert json.contains('"status": "pass"')
assert json.contains('"module": "demo.jpms"')
