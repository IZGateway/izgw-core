package gov.cdc.izgateway.utils;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import lombok.extern.slf4j.Slf4j;

/**
 * Describes the processor the server is running on, read once from the operating system.
 * It is logged with the first "healthy" startup message so that differences in the hardware a
 * task lands on can be correlated with performance. Values the platform does not provide
 * (for example, on a developer workstation without /proc) are simply absent from the result.
 */
@Slf4j
public final class CpuInfo {
	private static final Path PROC_CPUINFO = Paths.get("/proc/cpuinfo");
	private static final Path CGROUP_CPU_MAX = Paths.get("/sys/fs/cgroup/cpu.max");

	private static final Function<String, Object> IGNORE = s -> null;
	private static final Function<String, Object> TEXT = s -> s;
	private static final Function<String, Object> NUMBER = s -> {
		try {
			return s.contains(".") ? (Object) Double.valueOf(s) : (Object) Long.valueOf(s);
		} catch (NumberFormatException e) {
			return s;	// e.g. a hex value such as 0xd0c stays text
		}
	};

	/**
	 * The /proc/cpuinfo keys that are kept, as they are logged (lower case, spaces as underscores),
	 * and how to convert each value.
	 */
	private static final Map<String, Function<String, Object>> FIELDS = new LinkedHashMap<>();
	static {
		FIELDS.put("vendor_id", TEXT);
		FIELDS.put("model_name", TEXT);
		FIELDS.put("cpu_family", NUMBER);
		FIELDS.put("model", NUMBER);
		FIELDS.put("stepping", NUMBER);
		FIELDS.put("microcode", TEXT);		// hex, such as 0x5003604
		FIELDS.put("cache_size", TEXT);		// includes a unit, such as 36608 KB
		FIELDS.put("cpu_mhz", NUMBER);
		FIELDS.put("cpu_implementer", TEXT);	// ARM processors report these two
		FIELDS.put("cpu_part", TEXT);		// instead of a model name
	}

	private CpuInfo() {
	}

	/**
	 * Read the CPU information for this server.  Never throws; values that cannot be read are absent.
	 * @return The CPU information, in the order it should be logged
	 */
	public static Map<String, Object> read() {
		String cpuMax = readFile(CGROUP_CPU_MAX);
		if (!Files.isReadable(PROC_CPUINFO)) {
			return parse(null, cpuMax);
		}
		try (Reader r = Files.newBufferedReader(PROC_CPUINFO, StandardCharsets.UTF_8)) {
			return parse(r, cpuMax);
		} catch (IOException | RuntimeException e) {
			log.debug("Cannot read {}: {}", PROC_CPUINFO, e.getMessage());
			return parse(null, cpuMax);
		}
	}

	private static String readFile(Path path) {
		try {
			return Files.isReadable(path) ? Files.readString(path).trim() : null;
		} catch (IOException | RuntimeException e) {
			log.debug("Cannot read {}: {}", path, e.getMessage());
			return null;
		}
	}

	/**
	 * Parse the contents of /proc/cpuinfo.
	 * @param cpuinfo	The /proc/cpuinfo content, or null if unavailable
	 * @param cgroupCpuMax	The content of cpu.max, or null if unavailable
	 * @return	The CPU information
	 */
	static Map<String, Object> parse(Reader cpuinfo, String cgroupCpuMax) {
		Map<String, Object> info = new LinkedHashMap<>();
		Set<String> models = new HashSet<>();
		int processors = 0;
		if (cpuinfo != null) {
			try (BufferedReader br = new BufferedReader(cpuinfo)) {
				for (String line = br.readLine(); line != null; line = br.readLine()) {
					int colon = line.indexOf(':');
					if (colon < 0) {
						continue;
					}
					String key = line.substring(0, colon).trim().replace(' ', '_').toLowerCase(Locale.ROOT);
					String value = line.substring(colon + 1).trim();
					if ("processor".equals(key)) {
						processors++;
					} else if ("model_name".equals(key)) {
						models.add(value);
					}
					// The first processor's value wins; keys that are not kept convert to null and are not added.
					info.computeIfAbsent(key, k -> FIELDS.getOrDefault(k, IGNORE).apply(value));
				}
			} catch (IOException e) {
				log.debug("Cannot finish reading cpu information: {}", e.getMessage());
			}
		}
		info.put("processors", processors);
		info.put("distinct_models", models.size());
		info.put("available_processors", Runtime.getRuntime().availableProcessors());
		info.put("arch", System.getProperty("os.arch"));
		if (cgroupCpuMax != null) {
			info.put("cgroup_cpu_max", cgroupCpuMax);
		}
		return info;
	}
}
