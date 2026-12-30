"""Typed fixed JVM-role options. No SDK discovery, import or execution."""
import re

ROLES = {'launcher', 'driver', 'unit', 'server'}


def validate(caps):
    if not isinstance(caps, dict) or set(caps) != ROLES or any(
            type(v) is not int or not 32 <= v <= 65536 for v in caps.values()):
        raise ValueError('JVM caps require launcher/driver/unit/server integer MiB (32..65536)')
    return caps


def startup_environment(home, temp):
    """Fixed startup properties, including VMs whose launcher drops mutable -D args."""
    if any(re.fullmatch(r'/[A-Za-z0-9_./+-]+', path) is None for path in (home, temp)):
        raise ValueError('Typed JVM paths cannot contain shell quoting/whitespace')
    return {'JAVA_TOOL_OPTIONS': '-Duser.home=%s -Djava.io.tmpdir=%s' % (home, temp)}


def options(caps, home, temp):
    """Requested role options only; actual startup properties still require observation."""
    validate(caps)
    launcher = '-Xmx%dm -Djava.io.tmpdir=%s -Duser.home=%s' % (caps['launcher'], temp, home)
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
    return {'requested_max_heap_mib': dict(caps),
            'requested_startup_environment': startup_environment(home, temp), 'approved_java': java,
            'approved_jdk': jdk, 'requested_home': home, 'requested_temp': temp,
            'effective_runtime': 'UNOBSERVED: require admitted process/report evidence',
            'driver_user_home': 'UNPROVEN: fixed startup properties requested; require actual early and build-time observations'}


CAP_FIELDS = {'heap', 'metaspace', 'code', 'direct', 'processors'}


def size(value):
    match = re.fullmatch(r'([0-9]+)([kKmMgG]?)', value)
    if match is None:
        raise ValueError('Unsupported JVM size')
    return int(match[1]) * 1024 ** {'': 0, 'k': 1, 'm': 2, 'g': 3}[match[2].lower()]


def parsed_flags(tokens):
    """Keep every duplicate/override; never pick a convenient last value."""
    result = {k: [] for k in CAP_FIELDS}
    aliases = dict(MaxHeapSize='heap', MaxMetaspaceSize='metaspace', ReservedCodeCacheSize='code',
                   MaxDirectMemorySize='direct', ActiveProcessorCount='processors')
    for token in tokens:
        if token.startswith('-Xmx'):
            result['heap'].append(size(token[4:]))
        elif token.startswith('-XX:') and '=' in token:
            key, value = token[4:].split('=', 1)
            if key in aliases:
                result[aliases[key]].append(int(value) if key == 'ActiveProcessorCount' else size(value))
    return result
