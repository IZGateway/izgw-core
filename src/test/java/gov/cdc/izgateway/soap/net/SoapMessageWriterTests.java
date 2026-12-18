package gov.cdc.izgateway.soap.net;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringWriter;

import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamWriter;

import org.junit.jupiter.api.Test;

import gov.cdc.izgateway.soap.message.FaultMessage;

/**
 * Verifies that the fault text written for the logs (filtering=true) contains no HL7 content
 * that may hold patient data. All message content is synthetic.
 */
class SoapMessageWriterTests {
	private static final String PATIENT_NAME = "DOE^JANE";
	private static final String HL7_TEXT = "Rejected:\rMSA|AE|CTRL0002\rQPD|Z34^Request^CDCPHINVS|QRY0001|" + PATIENT_NAME + "^Q";

	private static String writeFault(boolean filtering) throws Exception {
		// A destination can return a fault in the Hub format, with text of its own in each element.
		FaultMessage fault = new FaultMessage("urn:test");
		fault.setFaultName("HubClientFault");
		fault.setReason(HL7_TEXT);
		fault.setSummary(HL7_TEXT);
		fault.setDetail(HL7_TEXT);
		fault.setDiagnostics(HL7_TEXT);
		fault.setOriginal(HL7_TEXT);
		fault.setRetry("CONTACT_SUPPORT");

		StringWriter out = new StringWriter();
		XMLStreamWriter w = XMLOutputFactory.newInstance().createXMLStreamWriter(out);
		w.writeStartElement("Fault");
		new SoapMessageWriter(fault, w, filtering).writeFaultContent();
		w.writeEndElement();
		w.close();
		return out.toString();
	}

	@Test
	void filteredFaultContentHasNoPatientData() throws Exception {
		String xml = writeFault(true);

		assertFalse(xml.contains(PATIENT_NAME), xml);
		// The Summary element is written without white space.
		assertTrue(xml.contains("<Summary>Rejected:MSA|AE|CTRL0002QPD|...[masked]...</Summary>"), xml);
	}

	@Test
	void unfilteredFaultContentDoesNotChange() throws Exception {
		String xml = writeFault(false);

		assertTrue(xml.contains("<Summary>Rejected:MSA|AE|CTRL0002QPD|Z34^Request^CDCPHINVS|QRY0001|" + PATIENT_NAME + "^Q</Summary>"), xml);
	}
}
