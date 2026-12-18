package gov.cdc.izgateway.logging.markers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import gov.cdc.izgateway.configuration.AppProperties;
import gov.cdc.izgateway.logging.RequestContext;
import gov.cdc.izgateway.soap.SoapControllerBase;
import gov.cdc.izgateway.soap.fault.HubClientFault;
import gov.cdc.izgateway.soap.message.FaultMessage;
import net.logstash.logback.encoder.LogstashEncoder;

/**
 * Verifies that HL7 content in an exception does not reach the logs (IGDD-4083).
 * A destination can return a fault whose text contains a full HL7 response. The QPD
 * segment of that response repeats the patient data from the query.
 *
 * All message content in this class is synthetic.
 */
class Markers2Tests {
	private static final String PATIENT_NAME = "DOE^JANE";
	private static final String PATIENT_DOB = "19000101";
	private static final String PATIENT_ADDRESS = "1 SYNTHETIC ST";
	private static final String MASKED = "QPD|...[masked]...";

	private static final String MSH = "MSH|^~\\&|TESTAPP|TESTFAC|IZGW|IZGW|20260101120000||RSP^K11^RSP_K11|CTRL0001|P|2.5.1";
	private static final String MSA = "MSA|AE|CTRL0002";
	private static final String ERR = "ERR||MSH^1^6|999^ApplicationError^HL70357|E";
	private static final String QAK = "QAK|QRY0001|AE|Z34^Request Immunization History^CDCPHINVS";
	private static final String QPD = "QPD|Z34^Request Immunization History^CDCPHINVS|QRY0001|12345^^^TESTFAC^MR|"
		+ PATIENT_NAME + "^Q^^^^L||" + PATIENT_DOB + "|F|" + PATIENT_ADDRESS + "^^NOWHERE^ZZ^00000";

	private static final String HL7_RESPONSE = String.join("\r", MSH, MSA, ERR, QAK, QPD);
	private static final String REASON = "Query rejected. Original HL7 Response:\r" + HL7_RESPONSE;
	/** Some systems send the separator as the two characters backslash and r. */
	private static final String REASON_WITH_ESCAPED_SEPARATORS = REASON.replace("\r", "\\r");

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private static AppProperties previousInstance;

	private Logger logger;
	private ListAppender<ILoggingEvent> appender;
	private LogstashEncoder encoder;

	@BeforeAll
	static void initAppProperties() throws Exception {
		// logFault creates a TransactionData, and its constructor reads AppProperties.isProduction().
		// A new AppProperties registers itself as the global instance, so save the previous one.
		previousInstance = AppProperties.getInstance();
		AppProperties props = new AppProperties();
		Field serverMode = AppProperties.class.getDeclaredField("serverMode");
		serverMode.setAccessible(true);
		serverMode.set(props, AppProperties.PROD_MODE_VALUE);
	}

	@AfterAll
	static void restoreAppProperties() throws Exception {
		Field instance = AppProperties.class.getDeclaredField("instance");
		instance.setAccessible(true);
		instance.set(null, previousInstance);
	}

	@BeforeEach
	void setUp() {
		logger = (Logger) LoggerFactory.getLogger(SoapControllerBase.class);
		appender = new ListAppender<>();
		appender.start();
		logger.addAppender(appender);
		// The consumers write their logs with this encoder, so it shows the complete log entry.
		encoder = new LogstashEncoder();
		encoder.setContext((LoggerContext) LoggerFactory.getILoggerFactory());
		encoder.start();
		// logFault expects the TransactionData of the request.
		RequestContext.init();
	}

	@AfterEach
	void tearDown() {
		logger.detachAppender(appender);
		encoder.stop();
		RequestContext.clear();
	}

	private static HubClientFault destinationFault(String reason) {
		FaultMessage result = new FaultMessage("urn:test");
		result.setFaultName("SecurityFault");
		result.setReason(reason);
		return HubClientFault.clientThrewFault(null, null, 500,
			new ByteArrayInputStream("<ErrorText/>".getBytes(StandardCharsets.UTF_8)), result, "/test");
	}

	private JsonNode encode(ILoggingEvent event) throws Exception {
		JsonNode json = MAPPER.readTree(encoder.encode(event));
		// No part of the log entry can contain the patient data.
		assertNoPatientData(json.toString());
		return json;
	}

	private static void assertNoPatientData(String text) {
		assertFalse(text.contains(PATIENT_NAME), "Patient name is in the log entry: " + text);
		assertFalse(text.contains(PATIENT_DOB), "Patient date of birth is in the log entry: " + text);
		assertFalse(text.contains(PATIENT_ADDRESS), "Patient address is in the log entry: " + text);
	}

	/** Get the value of one field of the log entry, and make sure that the field itself is masked. */
	private static String maskedField(JsonNode json, String name) {
		assertTrue(json.has(name), name + " is not in the log entry: " + json);
		String value = json.get(name).isTextual() ? json.get(name).asText() : json.get(name).toString();
		assertNoPatientData(value);
		assertTrue(value.contains(MASKED), name + " does not show the mask: " + value);
		return value;
	}

	@Test
	void logFaultMasksHL7ContentInEachFieldOfTheLogEntry() throws Exception {
		HubClientFault fault = destinationFault(REASON);
		// The test is only valid if the fault carries the patient data.
		assertTrue(fault.getMessage().contains(PATIENT_NAME));

		SoapControllerBase.logFault(fault);

		assertEquals(1, appender.list.size());
		JsonNode json = encode(appender.list.get(0));
		for (String name : List.of("message", "exceptionMessage", "stack_trace", "detail")) {
			String value = maskedField(json, name);
			// Segments that hold no patient data stay complete in the log entry.
			for (String segment : List.of(MSH, MSA, ERR, QAK)) {
				assertTrue(value.contains(segment), name + " does not contain " + segment + ": " + value);
			}
		}
	}

	@Test
	void logFaultMasksHL7ContentWhenTheSeparatorIsEscapedText() throws Exception {
		HubClientFault fault = destinationFault(REASON_WITH_ESCAPED_SEPARATORS);
		assertTrue(fault.getMessage().contains(PATIENT_NAME));

		SoapControllerBase.logFault(fault);

		assertEquals(1, appender.list.size());
		JsonNode json = encode(appender.list.get(0));
		for (String name : List.of("message", "exceptionMessage", "stack_trace", "detail")) {
			maskedField(json, name);
		}
	}

	@Test
	void logFaultDoesNotChangeTheFaultReturnedToTheSender() {
		HubClientFault fault = destinationFault(REASON);

		SoapControllerBase.logFault(fault);

		assertEquals(REASON, fault.getDetail());
		FaultMessage response = new FaultMessage(fault, "urn:test");
		assertEquals(REASON, response.getDetail());
		assertTrue(response.getReason().contains(HL7_RESPONSE));
	}

	@Test
	void wrapExceptionAsFaultMasksHL7ContentInTheLogEntry() throws Exception {
		SoapControllerBase.wrapExceptionAsFault(new IllegalStateException(REASON));

		assertEquals(1, appender.list.size());
		JsonNode json = encode(appender.list.get(0));
		for (String name : List.of("message", "exceptionMessage", "stack_trace")) {
			maskedField(json, name);
		}
	}

	@Test
	void appendMasksHL7ContentInACauseChain() throws Exception {
		Exception cause = new IllegalStateException(REASON);
		Exception wrapper = new RuntimeException("Send failed", cause);

		Logger testLogger = (Logger) LoggerFactory.getLogger(Markers2Tests.class);
		testLogger.addAppender(appender);
		try {
			testLogger.error(Markers2.append(wrapper), "Send failed");
		} finally {
			testLogger.detachAppender(appender);
		}

		assertEquals(1, appender.list.size());
		JsonNode json = encode(appender.list.get(0));
		maskedField(json, "cause");
		maskedField(json, "stack_trace");
	}

	@Test
	void appendKeepsAMessageThatHasNoHL7Content() throws Exception {
		Logger testLogger = (Logger) LoggerFactory.getLogger(Markers2Tests.class);
		testLogger.addAppender(appender);
		try {
			testLogger.error(Markers2.append(new IllegalStateException("Connection refused")), "Send failed");
		} finally {
			testLogger.detachAppender(appender);
		}

		JsonNode json = encode(appender.list.get(0));
		assertEquals("Connection refused", json.get("exceptionMessage").asText());
		assertEquals("IllegalStateException", json.get("exception").asText());
	}
}
