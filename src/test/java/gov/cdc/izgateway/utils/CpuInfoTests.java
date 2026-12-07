package gov.cdc.izgateway.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.StringReader;
import java.util.Map;

import org.junit.jupiter.api.Test;

class CpuInfoTests {
	private static final String SAMPLE = """
		processor	: 0
		vendor_id	: GenuineIntel
		cpu family	: 6
		model		: 85
		model name	: Intel(R) Xeon(R) Platinum 8259CL CPU @ 2.50GHz
		stepping	: 7
		microcode	: 0x5003604
		cpu MHz		: 2499.998
		cache size	: 36608 KB

		processor	: 1
		vendor_id	: GenuineIntel
		cpu family	: 6
		model		: 85
		model name	: Intel(R) Xeon(R) Platinum 8259CL CPU @ 2.50GHz
		stepping	: 7
		cpu MHz		: 2500.000
		cache size	: 36608 KB
		""";

	@Test
	void testParsesFirstProcessorAndCounts() {
		Map<String, Object> info = CpuInfo.parse(new StringReader(SAMPLE), "400000 100000");
		assertEquals("GenuineIntel", info.get("vendor_id"));
		assertEquals("Intel(R) Xeon(R) Platinum 8259CL CPU @ 2.50GHz", info.get("model_name"));
		assertEquals(6L, info.get("cpu_family"));
		assertEquals(85L, info.get("model"));
		assertEquals(7L, info.get("stepping"));
		assertEquals("0x5003604", info.get("microcode"));
		assertEquals(2499.998, info.get("cpu_mhz"));
		assertEquals("36608 KB", info.get("cache_size"));
		assertEquals(2, info.get("processors"));
		assertEquals(1, info.get("distinct_models"));
		assertEquals("400000 100000", info.get("cgroup_cpu_max"));
		assertNotNull(info.get("arch"));
	}

	@Test
	void testNonNumericValueStaysText() {
		String arm = "processor : 0\nCPU part : 0xd0c\ncpu family : abc\n";
		Map<String, Object> info = CpuInfo.parse(new StringReader(arm), null);
		assertEquals("0xd0c", info.get("cpu_part"));
		assertEquals("abc", info.get("cpu_family"));
	}

	@Test
	void testMissingProcIsNotAnError() {
		Map<String, Object> info = CpuInfo.parse(null, null);
		assertNull(info.get("model_name"));
		assertEquals(0, info.get("processors"));
		assertNull(info.get("cgroup_cpu_max"));
	}
}
