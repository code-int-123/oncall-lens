package io.oncalllens.connector;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.servicenow.ServiceNowConnector;
import io.oncalllens.http.FixtureTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.connector.api.Queries;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.connector.api.model.ChangeEvent;
import io.oncalllens.connector.api.model.CmdbCi;
import io.oncalllens.connector.api.model.Incident;
import io.oncalllens.security.SecretRedactor;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServiceNowConnectorTest {
    private final SecretRedactor redactor = new SecretRedactor();

    @Test
    void readsIncidentsChangesAndCmdbFromTableApi() {
        FixtureTransport transport = fixtures();
        ServiceNowConnector connector = connector(transport);

        List<Alert> alerts = connector.listAlerts(Queries.AlertQuery.defaults());
        assertEquals(1, alerts.size());
        assertEquals("INC0010001", alerts.getFirst().id());
        assertEquals("checkout-api", alerts.getFirst().service());
        assertEquals("critical", alerts.getFirst().severity());

        Incident incident = connector.getIncident("INC0010001").orElseThrow();
        assertEquals("Alex Chen", incident.responders().getFirst());
        assertTrue(incident.notes().getFirst().contains("Redis pool"));

        Incident bySysId = connector.getIncident("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa").orElseThrow();
        assertEquals("INC0010001", bySysId.id());

        List<ChangeEvent> changes = connector.recentChanges(new Queries.ChangeQuery("checkout-api", null, null));
        assertEquals("CHG0032140", changes.getFirst().id());
        assertTrue(changes.getFirst().summary().contains("maxTotal"));

        List<CmdbCi> cis = connector.lookupCmdb("checkout-api");
        assertEquals("checkout-api", cis.getFirst().name());
        assertEquals("cmdb_ci_appl", cis.getFirst().sysClassName());
    }

    @Test
    void writesWorkNotesWhenAsked() {
        FixtureTransport transport = fixtures()
                .on("PATCH", "/api/now/table/incident/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", "/fixtures/servicenow-note.json");
        ServiceNowConnector connector = connector(transport);
        connector.addIncidentNote("INC0010001", "Rolled traffic to the previous replica set.");
        assertEquals("PATCH", transport.lastMethod());
        assertTrue(transport.lastBody().contains("work_notes"));
        assertTrue(transport.lastBody().contains("previous replica set"));
    }

    private FixtureTransport fixtures() {
        return new FixtureTransport()
                .on("GET", "/api/now/table/incident/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", "/fixtures/servicenow-incident.json")
                .on("GET", "INC0010001", "/fixtures/servicenow-incidents.json")
                .on("GET", "/api/now/table/change_request", "/fixtures/servicenow-changes.json")
                .on("GET", "/api/now/table/cmdb_ci", "/fixtures/servicenow-cmdb.json")
                .on("GET", "/api/now/table/incident", "/fixtures/servicenow-incidents.json");
    }

    private ServiceNowConnector connector(FixtureTransport transport) {
        AppConfig.ServiceNow config = new AppConfig.ServiceNow();
        config.url = "https://lumencart.service-now.example";
        config.token = "sn-test-token";
        return new ServiceNowConnector(config, new JsonHttp(transport, redactor));
    }
}
