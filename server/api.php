<?php
// MP02-Schnittstelle zum Selbstbetreiben: Listen (App „Listen“) und Fragen an Claude (App „Frage“).
// Einrichtung:
//   1. Datenordner AUSSERHALB des Webordners anlegen, z. B. /var/lib/mp02, und den Pfad in der
//      Umgebungsvariable MP02_DATA setzen (oder unten den Standard anpassen).
//   2. Dort die Datei "token" mit einem langen Zufallswert anlegen (chmod 600). Dieselbe Zeichenfolge kommt
//      aufs Telefon als Download/mp02_token_listen.txt bzw. mp02_token_frage.txt.
//   3. Optional: Anthropic-API-Schluessel in die Datei "anthropic_key". Ohne Schluessel antwortet „Frage“
//      mit einer Platzhalter-Antwort (kostenloser Test der ganzen Kette).
//   4. Auf dem Telefon die Adresse dieser Datei in /sdcard/MP02/server.txt eintragen.
// Zugriff nur mit Token (Kopfzeile X-Token). Diese Datei enthaelt keine Geheimnisse.
declare(strict_types=1);
header('Content-Type: application/json; charset=utf-8');
define('DIR', rtrim((string)(getenv('MP02_DATA') ?: dirname(__DIR__, 2) . '/mp02-data'), '/'));

function fail(int $code, string $msg): never { http_response_code($code); echo json_encode(['fehler' => $msg]); exit; }

$token = trim((string)@file_get_contents(DIR . '/token'));
$given = $_SERVER['HTTP_X_TOKEN'] ?? ($_POST['token'] ?? '');
if ($token === '' || !hash_equals($token, (string)$given)) fail(403, 'Zugang verweigert');

function load(): array {
    $f = DIR . '/listen.json';
    $d = is_file($f) ? json_decode((string)file_get_contents($f), true) : null;
    return is_array($d) ? $d : ['Einkauf' => [], 'Erledigen' => []];
}
function save(array $d): void {
    $tmp = DIR . '/listen.tmp';
    file_put_contents($tmp, json_encode($d, JSON_UNESCAPED_UNICODE | JSON_PRETTY_PRINT), LOCK_EX);
    rename($tmp, DIR . '/listen.json');
}
function add(array &$d, string $liste, string $t): void {
    $liste = trim($liste) ?: 'Einkauf';
    $t = trim($t);
    if ($t === '') return;
    foreach ($d[$liste] ?? [] as $it) if (mb_strtolower($it['t']) === mb_strtolower($t) && !$it['done']) return;
    $d[$liste][] = ['t' => $t, 'done' => false];
}

$a = $_REQUEST['a'] ?? '';
$d = load();

switch ($a) {
    case 'listen':
        $out = [];
        foreach ($d as $name => $items) $out[] = ['name' => $name, 'items' => $items];
        echo json_encode(['listen' => $out], JSON_UNESCAPED_UNICODE);
        break;
    case 'add':
        add($d, (string)($_POST['liste'] ?? ''), (string)($_POST['t'] ?? ''));
        save($d); echo json_encode(['ok' => true]);
        break;
    case 'toggle':
        // Eintrag ueber Text und erwarteten Zustand finden, nicht nur ueber die Position: Positionen verschieben sich
        // durch "aufraeumen" oder Aenderungen von anderen Geraeten. Ohne t (alte App) gilt weiter die Position.
        $l = (string)($_POST['liste'] ?? ''); $i = (int)($_POST['i'] ?? -1);
        if (isset($_POST['t'])) {
            $t = (string)$_POST['t']; $war = ($_POST['done'] ?? '0') === '1';
            if (!(isset($d[$l][$i]) && $d[$l][$i]['t'] === $t && (bool)$d[$l][$i]['done'] === $war)) {
                $i = -1;
                foreach ($d[$l] ?? [] as $j => $it) if ($it['t'] === $t && (bool)$it['done'] === $war) { $i = $j; break; }
            }
            if ($i >= 0 && isset($d[$l][$i])) { $d[$l][$i]['done'] = !$war; save($d); } // veraltet (schon umgeschaltet/entfernt): nichts tun
        } elseif (isset($d[$l][$i])) { $d[$l][$i]['done'] = !$d[$l][$i]['done']; save($d); }
        echo json_encode(['ok' => true]);
        break;
    case 'aufraeumen':
        $l = (string)($_POST['liste'] ?? '');
        if (isset($d[$l])) { $d[$l] = array_values(array_filter($d[$l], fn($x) => !$x['done'])); save($d); }
        echo json_encode(['ok' => true]);
        break;
    case 'frage':
        echo json_encode(['antwort' => frage((string)($_POST['q'] ?? ''), $d)], JSON_UNESCAPED_UNICODE);
        break;
    default:
        fail(400, 'Unbekannte Aktion');
}

function frage(string $q, array &$d): string {
    $q = trim($q);
    if ($q === '') return 'Bitte eine Frage eingeben.';
    $key = trim((string)@file_get_contents(DIR . '/anthropic_key'));
    if ($key === '') return "Platzhalter (noch kein API-Schlüssel hinterlegt). Deine Frage kam an: „{$q}“";
    $system = 'Du hilfst einer Person auf ihrem Tastentelefon Punkt MP02 (2-Zoll-Bildschirm, keine Apps, kein Browser). '
        . 'Antworte auf Deutsch, knapp und konkret: höchstens 5 kurze Sätze, kein Markdown, keine Listen mit Sternchen. '
        . 'Wenn jemand etwas auf eine Liste setzen will, nutze das Werkzeug auf_liste. Vorhandene Listen: ' . implode(', ', array_keys($d)) . '.';
    $tools = [[
        'name' => 'auf_liste',
        'description' => 'Setzt einen Eintrag auf eine Liste (z. B. Einkauf, Erledigen).',
        'input_schema' => ['type' => 'object', 'properties' => [
            'liste' => ['type' => 'string'], 'eintrag' => ['type' => 'string']], 'required' => ['liste', 'eintrag']],
    ]];
    $messages = [['role' => 'user', 'content' => $q]];
    for ($runde = 0; $runde < 3; $runde++) {
        $r = claude($key, $system, $messages, $tools);
        if (!is_array($r) || !isset($r['content'])) return 'Claude ist gerade nicht erreichbar.';
        $text = ''; $calls = [];
        foreach ($r['content'] as $c) {
            if ($c['type'] === 'text') $text .= $c['text'];
            if ($c['type'] === 'tool_use') $calls[] = $c;
        }
        if (($r['stop_reason'] ?? '') !== 'tool_use' || !$calls) return trim($text);
        $messages[] = ['role' => 'assistant', 'content' => $r['content']];
        $results = [];
        foreach ($calls as $c) {
            add($d, (string)($c['input']['liste'] ?? 'Einkauf'), (string)($c['input']['eintrag'] ?? ''));
            $results[] = ['type' => 'tool_result', 'tool_use_id' => $c['id'], 'content' => 'eingetragen'];
        }
        save($d);
        $messages[] = ['role' => 'user', 'content' => $results];
    }
    return 'Erledigt.';
}

function claude(string $key, string $system, array $messages, array $tools): ?array {
    $ch = curl_init('https://api.anthropic.com/v1/messages');
    curl_setopt_array($ch, [
        CURLOPT_POST => true, CURLOPT_RETURNTRANSFER => true, CURLOPT_TIMEOUT => 45,
        CURLOPT_HTTPHEADER => ['content-type: application/json', 'x-api-key: ' . $key, 'anthropic-version: 2023-06-01'],
        CURLOPT_POSTFIELDS => json_encode(['model' => 'claude-haiku-5-5', 'max_tokens' => 400, 'system' => $system,
            'messages' => $messages, 'tools' => $tools], JSON_UNESCAPED_UNICODE),
    ]);
    $out = curl_exec($ch);
    curl_close($ch);
    return $out ? json_decode((string)$out, true) : null;
}
