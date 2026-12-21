"""Typed fixed JVM-role options. No SDK discovery, import or execution."""
import re

ROLES = {'launcher', 'driver', 'unit', 'server'}


def validate(caps):
    if not isinstance(caps, dict) or set(caps) != ROLES or any(
            type(v) is not int or not 32 <= v <= 65536 for v in caps.values()):
        raise ValueError('JVM caps require launcher/driver/unit/server integer MiB (32..65536)')
    return caps


def options(caps, home, temp):
    """Requested options only; driver user.home is deliberately not asserted."""
    validate(caps)
    launcher = '-Xmx%dm -Djava.io.tmpdir=%s' % (caps['launcher'], temp)
    # Fixed path spellings cannot smuggle new JVM flags through JAVA_OPTS.
    if any(re.fullmatch(r'/[A-Za-z0-9_./+-]+', path) is None for path in (home, temp)):
        raise ValueError('Typed JVM paths cannot contain shell quoting/whitespace')
    args = ['-Dorg.gradle.jvmargs=-Xmx%dm -Djava.io.tmpdir=%s' % (caps['driver'], temp),
            '-PlvTempDir=' + temp, '-PlvHomeDir=' + home,
            '-PlvUnitMaxHeapMiB=' + str(caps['unit']),
            '-PlvServerMaxHeapMiB=' + str(caps['server'])]
    return launcher, args


def report(caps, java, jdk, home, temp):
    validate(caps)
    return {'requested_max_heap_mib': dict(caps), 'approved_java': java,
            'approved_jdk': jdk, 'requested_home': home, 'requested_temp': temp,
            'effective_runtime': 'UNOBSERVED: require admitted process/report evidence',
            'driver_user_home': 'UNPROVEN: Gradle may strip user.home from driver options'}
