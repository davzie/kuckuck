# Einmalige Ergaenzung von de.json (zweite Uebersetzungsrunde); bereits eingearbeitet, bleibt als Beispiel.
import json, os
p = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'de.json')
d = json.load(open(p))
d['com.android.settings'].update({
    "security_status_summary_unknown": "Dienst eingestellt",
    "security_status_summary_retrieving": "Dienst eingestellt"
})
d['com.android.phone'] = {
    "call_barring": "Anrufsperre",
    "wifi_auth_password_wrong": "Passwort möglicherweise falsch",
    "callFailed_normal": "Anruf beendet",
    "callFailed_no_user_responding": "Keine Antwort",
    "callFailed_no_answer_from_user": "Teilnehmer meldet sich nicht",
    "callFailed_call_rejected": "Anruf abgelehnt",
    "callFailed_number_changed": "Rufnummer geändert",
    "callFailed_network_out_of_order": "Netz gestört",
    "callFailed_tempopary_failure": "Vorübergehende Störung",
    "callFailed_destination_out_of_order": "Ziel nicht erreichbar",
    "callFailed_no_circuit_avail": "Keine Leitung verfügbar",
    "callFailed_no_route_to_destination": "Ziel nicht erreichbar",
    "callFailed_switching_equipment_congestion": "Netz überlastet",
    "callFailed_resources_unavailable_or_unspecified": "Netz nicht verfügbar",
    "callFailed_requested_facility_not_subscribed": "Dienst nicht gebucht",
    "callFailed_operator_determined_barring": "Vom Netzbetreiber gesperrt",
    "callFailed_normal_unspecified": "Anruf beendet",
    "callFailed_interworking_unspecified": "Verbindungsfehler",
    "callFailed_protocol_error_unspecified": "Verbindungsfehler",
    "PERSOSUBSTATE_SIM_SIM_ENTRY": "SIM-Entsperr-PIN",
    "PERSOSUBSTATE_SIM_NETWORK_ENTRY": "PIN zur Netzentsperrung der SIM",
    "PERSOSUBSTATE_SIM_NETWORK_PUK_ENTRY": "PUK eingeben",
    "PERSOSUBSTATE_SIM_SIM_PUK_ENTRY": "PUK eingeben",
    "PERSOSUBSTATE_SIM_SIM_ERROR": "SIM-Entsperrung fehlgeschlagen.",
    "PERSOSUBSTATE_SIM_NETWORK_ERROR": "Netzentsperrung der SIM fehlgeschlagen."
}
json.dump(d, open(p, 'w'), ensure_ascii=False, indent=0)
print('ok')
