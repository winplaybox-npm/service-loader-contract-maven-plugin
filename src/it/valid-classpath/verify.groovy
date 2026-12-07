def log = new File(basedir, 'build.log').text
assert log.contains('service-loader-contract: PASS (exit 0)')
def json = new File(basedir, 'target/service-loader-contract/report.json').text
assert json.contains('"status": "pass"')
assert !json.contains(basedir.absolutePath)
