"""Closed native probe profiles; no caller-supplied duration or resource limits."""
STANDARD_STAGES = ("smoke", "feature", "restart")
NATURAL_EGG_STAGE = "natural-egg"
NATURAL_EGG_CASE = "native_natural_egg_source"
NATURAL_EGG_TICKS = 12400


def limits_for(stage):
    if stage not in (*STANDARD_STAGES, NATURAL_EGG_STAGE):
        raise ValueError("unknown probe stage")
    return {"wall_seconds": 660 if stage == NATURAL_EGG_STAGE else 90,
            "overall_alarm_seconds": 900 if stage == NATURAL_EGG_STAGE else 240,
            "rss_kib": 4*1024*1024, "cpus": 2, "log_bytes": 2*1024*1024,
            "stop_seconds": 10, "disk_bytes": 128*1024*1024}
