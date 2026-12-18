package gov.cdc.izgateway.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/**
 * Tests of {@link HL7Utils#maskSegments(String)}. All message content is synthetic.
 */
class HL7UtilsTests {
	private static final String MSH = "MSH|^~\\&|TESTAPP|TESTFAC|IZGW|IZGW|20260101120000||RSP^K11^RSP_K11|CTRL0001|P|2.5.1";
	private static final String MSA = "MSA|AE|CTRL0002";
	private static final String QPD = "QPD|Z34^Request Immunization History^CDCPHINVS|QRY0001|DOE^JANE^Q^^^^L||19000101|F";
	private static final String MASKED_QPD = "QPD|...[masked]...";

	@Test
	void nullStaysNull() {
		assertNull(HL7Utils.maskSegments(null));
	}

	@Test
	void textWithoutSegmentsDoesNotChange() {
		String text = "Connection refused: no route to host (10.0.0.1), see C:\\reports\\new";
		assertEquals(text, HL7Utils.maskSegments(text));
	}

	@Test
	void messageStructureInMSH9IsNotASegmentStart() {
		// K11 follows an underscore, it is part of the MSH-9 field and not a segment name.
		assertEquals(MSH + "\r" + MSA + "\r" + MASKED_QPD,
			HL7Utils.maskSegments(MSH + "\r" + MSA + "\r" + QPD));
	}

	@Test
	void triggerEventInMSH9IsNotASegmentStart() {
		String msh = "MSH|^~\\&|TESTAPP|TESTFAC|IZGW|IZGW|20260101120000||VXU^V04|CTRL0001|P|2.5.1";
		assertEquals(msh, HL7Utils.maskSegments(msh));
	}

	@Test
	void segmentAfterCarriageReturnOrLineFeedIsMasked() {
		assertEquals(MSA + "\r" + MASKED_QPD + "\n" + MSA,
			HL7Utils.maskSegments(MSA + "\r" + QPD + "\n" + MSA));
	}

	@Test
	void segmentAfterEscapedCarriageReturnIsMasked() {
		// The separator is the two characters backslash and r.
		assertEquals(MSH + "\\r" + MSA + "\\r" + MASKED_QPD,
			HL7Utils.maskSegments(MSH + "\\r" + MSA + "\\r" + QPD));
	}

	@Test
	void segmentAfterEscapedLineFeedIsMasked() {
		assertEquals(MSA + "\\n" + MASKED_QPD, HL7Utils.maskSegments(MSA + "\\n" + QPD));
	}

	@Test
	void allowedSegmentAfterAMaskedSegmentStaysWithEachSeparator() {
		for (String separator : new String[] { "\r", "\n", "\\r", "\\n" }) {
			assertEquals(MASKED_QPD + separator + MSA,
				HL7Utils.maskSegments(QPD + separator + MSA), "Separator " + separator);
		}
	}

	@Test
	void maskedSegmentAfterAMaskedSegmentIsMaskedWithEachSeparator() {
		for (String separator : new String[] { "\r", "\n", "\\r", "\\n" }) {
			assertEquals(MASKED_QPD + separator + "PID|...[masked]..." + separator + MSA,
				HL7Utils.maskSegments(QPD + separator + "PID|1||12345^^^TESTFAC^MR||DOE^JANE" + separator + MSA),
				"Separator " + separator);
		}
	}

	@Test
	void backslashInAMaskedSegmentIsNotInTheResult() {
		assertEquals(MASKED_QPD, HL7Utils.maskSegments("QPD|DOE^JANE\\"));
		assertEquals(MASKED_QPD, HL7Utils.maskSegments("QPD|DOE\\T\\JANE\\\\"));
	}

	@Test
	void segmentAfterOtherTextIsMasked() {
		assertEquals("Original HL7 Response: " + MASKED_QPD, HL7Utils.maskSegments("Original HL7 Response: " + QPD));
		assertEquals("Response:" + MASKED_QPD, HL7Utils.maskSegments("Response:" + QPD));
		// A field separator before the name does not prevent the mask.
		assertEquals("MSA|AE|CTRL0002|" + MASKED_QPD, HL7Utils.maskSegments("MSA|AE|CTRL0002|" + QPD));
	}
}
