def log = new File(basedir, 'build.log').text
assert log.contains('SLC401 bundled-provider-not-registered')
assert log.contains('ServicesResourceTransformer')
