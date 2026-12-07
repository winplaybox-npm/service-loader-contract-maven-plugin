def log = new File(basedir, 'build.log').text
assert log.contains('SLC201 provider-class-missing')
assert log.contains('1 violation(s)')
