package com.fabiocati.firenzebus.shared.data.remote

import com.fabiocati.firenzebus.shared.data.mock.FlorenceSeedData
import com.fabiocati.firenzebus.shared.domain.model.GeoPoint
import kotlin.math.cos
import kotlin.math.hypot

data class GtfsRouteMeta(
    val gtfsRouteId: String,
    val shortName: String,
    val longName: String,
    val colorHex: String,
    val isCenterLine: Boolean,
)

data class GtfsStopMeta(
    val gtfsStopId: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val hubStopId: String?,
)

/**
 * Official Autolinee Toscane GTFS static lookup table for Florence urban service (agency_id = "UFI"),
 * paired with Regione Toscana live GTFS-RT feeds (https://dati.toscana.it/dataset/rt-oraritr).
 */
object FlorenceGtfsCatalog {

    private val extraPalette = listOf(
        "#0A58CA", "#0E7C6B", "#D95B16", "#7A3EB1",
        "#1E7E34", "#C2255C", "#0077B6", "#B45309",
        "#2B6CB0", "#0D9488", "#6D28D9", "#BE123C",
    )

    private val seedColors: Map<String, String> =
        FlorenceSeedData.lines.associate { it.id to it.colorHex }

    val routesByGtfsId: Map<String, GtfsRouteMeta> by lazy {
        buildMap {
            for (line in RAW_ROUTES.lineSequence()) {
                if (line.isBlank()) continue
                val parts = line.split('|')
                if (parts.size < 3) continue
                val gtfsId = parts[0]
                val shortName = parts[1]
                val longName = parts[2]
                val color = seedColors[shortName]
                    ?: extraPalette[(shortName.hashCode().and(0x7FFFFFFF)) % extraPalette.size]
                put(
                    gtfsId,
                    GtfsRouteMeta(
                        gtfsRouteId = gtfsId,
                        shortName = shortName,
                        longName = longName,
                        colorHex = color,
                        isCenterLine = shortName.startsWith("C", ignoreCase = true),
                    )
                )
            }
        }
    }

    val routesByShortName: Map<String, GtfsRouteMeta> by lazy {
        routesByGtfsId.values.associateBy { it.shortName }
    }

    val stopsByGtfsId: Map<String, GtfsStopMeta> by lazy {
        buildMap {
            for (chunk in RAW_STOP_CHUNKS) {
                for (line in chunk.lineSequence()) {
                    if (line.isBlank()) continue
                    val parts = line.split('|')
                    if (parts.size < 5) continue
                    val lat = parts[2].toDoubleOrNull() ?: continue
                    val lon = parts[3].toDoubleOrNull() ?: continue
                    put(
                        parts[0],
                        GtfsStopMeta(
                            gtfsStopId = parts[0],
                            name = parts[1],
                            latitude = lat,
                            longitude = lon,
                            hubStopId = parts[4].ifBlank { null },
                        )
                    )
                }
            }
        }
    }

    /**
     * Projects any real WGS84 coordinate in Florence onto the normalized 420x500 editorial canvas
     * used for offline fallback rendering and line mini-maps.
     */
    fun toGeoPoint(latitude: Double, longitude: Double): GeoPoint {
        val x = ((longitude - 11.215) / (11.288 - 11.215) * 420.0).toFloat().coerceIn(8f, 412f)
        val y = ((43.794 - latitude) / (43.794 - 43.752) * 500.0).toFloat().coerceIn(8f, 492f)
        return GeoPoint(latitude = latitude, longitude = longitude, mapX = x, mapY = y)
    }

    fun nearestHubStopId(latitude: Double, longitude: Double, maxMeters: Double = 320.0): String? {
        var bestId: String? = null
        var bestDist = maxMeters
        for (hub in FlorenceSeedData.stops) {
            val dLat = (hub.location.latitude - latitude) * 111_320.0
            val dLon = (hub.location.longitude - longitude) * 111_320.0 * cos(43.77 * kotlin.math.PI / 180.0)
            val d = hypot(dLat, dLon)
            if (d < bestDist) {
                bestDist = d
                bestId = hub.id
            }
        }
        return bestId
    }

    fun isInGreaterFlorence(latitude: Double, longitude: Double): Boolean =
        latitude in 43.725..43.825 && longitude in 11.185..11.325

    private val RAW_ROUTES: String = """
1|15|Badia a Settimo - T1 De Andrè
1000|87|Signa FS - Campi Bisenzio Liceo Agnoletti
1001|89|Piovano Arlotto - Scuole Pirandello e Ghiberti
1002|S1|Scuola Campana - Scuola Spinelli
1003|S3|Scuola Marconi - Scuola Pettini
1006|84|San Marco Vecchio FS - via del Mezzetta/via Calasso Gignoro/via Cuoco
1093|80|Del Garbo T1 Morgagni - Polo Scientifico Liceo Agnoletti
1094|81|Viale Ariosto - Polo Scientifico Liceo Agnoletti
1095|34|Il Girone - Compiobbi - Ellera
1142|39P|Impruneta-La Presura
1198|4|Torregalli - via Massa scuola Ghiberti
1488|18|Il Girone - Tavarnuzze
1489|22|largo Caruso - Settignano
1490|60|piazzale Montelungo - Grassina - Antella
2|24|Bagno a Ripoli - Grassina
431|21|piazza della Libertà - La Querciola
432|26|San Colombano/Badia a Settimo - Torregalli
433|27|Pontignale Pace Mondiale - Vingone
434|303|Le Piagge FS - Calenzano centro
435|38|Porta Romana - Poggio Imperiale/Pian dei Giullari
436|40|Rifredi FS Vasco de Gama - Careggi - La Lastra/via Incontri
437|41|via dei Baldovini - Cascine del Riccio/via Pietriboni Galluzzo
438|42|Porta Romana - Marignolle
439|44|piazza Pier della Francesca - Piovano Arlotto
440|45|Fiesole piazza Mino - La Querciola
441|46|via Pietriboni Galluzzo - San Lorenzo a Greve/Starnina
442|47|Fiesole piazza Mino - Il Girone
443|48|Bagno a Ripoli - Villamagna
444|49|Bagno a Ripoli - Grassina/San Polo
445|50|piazza Pier della Francesca - Cimitero di Soffiano
446|51|Grassina - Pian di Grassina/slargo Lippi
447|59|T1 Morgagni - Polo Scientifico CNR
448|61|Settantottesimo Reggimento - Artigiani/San Vincenzo a Torri
449|62|Settantottesimo Reggimento - Pian dei Cerri/Artigiani
450|63|Settantottesimo Reggimento - Artigiani/San Vincenzo a Torri
451|64|Sesto Fiorentino Vittorio Veneto - Colonnata
452|66|T2 Guidoni - Polo Scientifico - Sesto FS
453|72|T1 Nenni - Lastra a Signa FS/Signa/Montelupo
454|73|Lastra a Signa - Spazzavento/San Vincenzo a Torri
455|75|Sant'Angelo a Lecore - Il Rosi
456|76|Sesto Fiorentino Vittorio Veneto - Sesto Fiorentino Volpaia
457|83|Torregalli - Signa/Porto di Mezzo
458|90|Pratignone FS - Officine Galileo/Maestri del Lavoro/GKN
459|91|Campi Bisenzio via Buozzi - M&R
460|93|T1 Batoni - GKN
461|94|Le Bagnese/Lastra a Signa FS - Officine Galileo/M&R
462|SF|piazza Edison - Maiano
463|1|via Faentina Salviati/Cure via Boccaccio - T1 Strozzi Fallaci
464|10|Libertà - Settignano
465|11|Salviatino - Galluzzo La Gora
466|12|Piazzale Michelangiolo - Stazione FS SMN - Rotonda Barbetti
467|13|Piazzale Michelangiolo - Rotonda Barbetti/Stazione FS SMN
468|14|Santa Maria Maggiore - Il Girone/via Rocca Tedalda
470|17|viale Verga - via Boito/Cascine
471|2|T1 piazza Dalmazia - Calenzano centro
472|20|largo Caruso - via Calasso Gignoro
473|23|T2 Guidoni - Sorgane/Bagno a Ripoli
474|25|Libertà - Pian di San Bartolo/Pratolino
475|28|T1 piazza Dalmazia - Sesto Fiorentino Volpaia
476|29|Rifredi FS Vasco de Gama - via Pratese/Ingromarket/Motorizzazione
477|3|Cure via Boccaccio - Nave a Rovezzano
478|30|Stazione Leopolda - Campi Bisenzio piazza Togliatti/via Galilei
479|31|piazzale Montelungo - Grassina
480|33|Rifredi FS Vasco de Gama - Careggi - Meyer - piazza Meyer
481|35|Stazione Leopolda - Campi Bisenzio Indicatore/via Magenta/piazza Togliatti
482|36|Stazione FS SMN - Cascine del Riccio
483|37|Stazione FS SMN - Tavarnuzze
484|5|Filarete Soffiano - Fanfani Tre Pietre
485|55|Poggetto Ingegneria - T1 Cascine Carlo Monni
486|56|Le Piagge FS - via Niccolò da Tolentino
487|57|T2 Belfiore - Calenzano Università
488|6|Torregalli - Novelli/Gignoro
489|68|Brozzi - T2 Guidoni
490|7|Libertà - Fiesole
491|77|Foggini T1 Federiga - La Casella
492|78|Foggini T1 Federiga - La Casella
493|8|T1 Strozzi Fallaci - Nave a Rovezzano
494|9|T1 Batoni/T1 Leopolda - T1 Federiga
495|92|Sesto FS - zona industriale Capalle
496|C3|piazza Beccaria - Leopolda
497|C4|Santa Maria Maggiore - P.O.Palagi
498|C1|Parterre - Santa Maria Soprarno/Porta Romana
500|C2|piazza Beccaria - Leopolda
715|43|Rifredi FS Vasco de Gama - Cereggi - Meyer - Serpiolle/Cercina/Pian di San Bartolo
846|67|Signa FS - Campi Bisenzio San Donnino
852|39|Impruneta-Bagnolo/Pozzolatico-Galluzzo-Firenze
853|65|Impruneta - Galluzzo/Tavarnuzze
854|85|Impruneta - Ospedale Annunziata - Istituto Volta
863|74|Calenzano Università - Carraia/Legri
92|32|piazzale Montelungo - Antella
998|82|Cure via Boccaccio - Istituto Volta
999|86|Campi Bisenzio Magenta - Sesto via Gramsci/Polo Scientifico
    """.trimIndent()

    private val RAW_STOPS_0: String = """
134512|Pecori Vecchietti|43.77274|11.25245|
134551|Basili Pratese|43.79838|11.20181|
134552|Basili Martucci|43.79815|11.20161|
134581|Pratellino Ponte al Pino|43.78287|11.27215|
134684|Landino|43.78383|11.25876|LIB
134702|Milton|43.78442|11.25584|
134804|Pistoiese Luccio|43.79409|11.18670|
134805|Pistoiese San Biagio|43.79445|11.19227|
134806|Firenze Via Pistoiese|43.79573|11.20280|
134809|Geminiani Poste|43.79848|11.20750|
134810|Pratese Primo Settembre|43.79872|11.19545|
134811|Pratese Magrini|43.79876|11.19573|
134868|Firenze Via Pistoiese|43.79392|11.18577|
134875|Pratese Palagio degli Spini|43.79942|11.19380|
134880|Via Pratese|43.80351|11.18620|
135162|Pratese Ferrarin|43.79929|11.19369|
135259|Via Pratese|43.80337|11.18624|
135547|Saponai|43.76757|11.25741|
135819|Pistoiese Sardegna|43.79437|11.19277|
135820|Pistoiese Baracca|43.79569|11.20332|
135905|T2 Guidoni Via Santoni|43.79921|11.20785|
135907|Pratese Sede At|43.80138|11.19021|
136400|Cavour Guelfa|43.77747|11.25782|SMA
136513|Firenze T2 Guidoni|43.79989|11.20891|
136514|Firenze T2 Guidoni|43.79993|11.20868|
136515|Firenze T2 Guidoni|43.79998|11.20848|
136552|Di Scandicci Amendola|43.75854|11.20123|
136558|Pollaiolo Fra' Diamante|43.77173|11.21931|
136559|Monticelli|43.77213|11.22530|
136560|Canova Sernesi|43.77487|11.21112|
136561|Canova Muricce|43.77501|11.21068|
136562|Canova Maccari|43.77630|11.20825|
136563|Canova Interno 25|43.77822|11.20144|
136564|Canova Bassi|43.77871|11.19931|
136565|Massa Sansepolcro|43.78091|11.19856|
136566|Ospedale Don Gnocchi|43.76040|11.20539|
136567|Di Scandicci Don Gnocchi|43.76079|11.20575|
136574|Foggini Talenti|43.77168|11.21229|
136575|Pollaiolo Ammannati|43.77220|11.22158|
136576|Cigoli|43.77272|11.21445|
136577|Canova Torri|43.77726|11.20492|
136578|Faentina Fusinato|43.79790|11.27431|
136579|Massa Bassi|43.78028|11.20112|
136580|Filarete Soffiano|43.76432|11.21766|
136581|Filarete Scuole|43.76578|11.21394|
136582|Di Soffiano|43.76668|11.22078|
136583|Starnina Soffiano|43.76799|11.22103|
136584|Masolino Pisana|43.77070|11.22130|
136585|Ospedale Torre Galli|43.75868|11.20254|
136586|Di Scandicci Torre Galli|43.75934|11.20342|
136587|Di Scandicci di Soffiano|43.76195|11.20694|
136588|Di Scandicci Pesellino|43.76241|11.20716|
136589|Di Scandicci Ronco Corto|43.76465|11.20992|
136590|Di Scandicci Filarete|43.76497|11.21048|
136591|Di Scandicci Arcipressi|43.76589|11.21185|
136592|Di Scandicci Bonaiuto|43.76706|11.21560|
136593|Starnina di Scandicci|43.76846|11.21885|
136594|Masolino Olivuzzo|43.77043|11.22141|
136595|La Federiga|43.77076|11.21225|
136596|Pisana Monticelli|43.77150|11.22379|
136597|Canova Villa Vogel|43.77625|11.20803|
136598|Massa Fedi|43.77968|11.20406|
136600|Olivuzzo|43.76855|11.22005|
136601|Pollaiolo Cigoli|43.77099|11.21478|
136602|Pollaiolo Cortona|43.77157|11.21797|
136726|Baccio della Casella|43.76911|11.19273|
136727|Baccio Livorno|43.76922|11.19554|
136728|Baccio Bibbiena|43.76924|11.19825|
136729|Baccio Poppi|43.76940|11.20230|
136730|Baccio Siena|43.76947|11.20190|
136731|Baccio San Quirico|43.76988|11.20581|
136732|Pisana Legnaia|43.77010|11.21476|
136733|Baccio Nenni|43.77019|11.20832|
136735|Bezzuoli Pampaloni|43.77301|11.20656|
136736|Pampaloni Muricce|43.77392|11.20914|
136737|Cavallaccio Palazzo Wanny|43.77426|11.19097|
136738|Piazza Batoni|43.77445|11.22122|
136739|Martini Scuole|43.77474|11.19756|
136740|Martini Bassi|43.77493|11.19724|
136741|Torcicoda Azalee|43.77513|11.22063|
136742|Torcicoda Tigli|43.77520|11.22036|
136743|Torcicoda Ginestre|43.77549|11.21838|
136744|Torcicoda Acacie|43.77586|11.21758|
136745|Martini Signorelli|43.77589|11.19416|
136747|Matteo di Giovanni|43.76596|11.21765|
136748|Nenni Arcipressi|43.76817|11.20997|
136749|Baccio Ponte a Greve|43.76904|11.19237|
136750|Baccio Maso da San Friano|43.76909|11.19591|
136751|Baccio Cavalori|43.76911|11.19840|
136752|Baccio Empoli|43.76979|11.20434|
136753|Pier della Francesca Pisana|43.77029|11.21215|
136754|Baccio Federiga|43.77040|11.21002|
136755|Piazza Pier della Francesca|43.77052|11.21214|
136756|Argin Grosso Santa Maria a Cintoia|43.78336|11.19622|
136758|Argin Grosso Canova|43.78392|11.19286|
136760|Foggini T1 Federiga|43.77234|11.21223|
136761|Lunga le Torri|43.77380|11.20430|
136762|Cavallaccio Gentileschi|43.77429|11.19117|
136764|Martini il Cavallaccio|43.77546|11.19462|
136765|Torcicoda Magnolie|43.77657|11.21609|
136766|Torcicoda Gerani|43.77663|11.21580|
136767|Arcipressi|43.76647|11.21219|
136768|Cimitero di Soffiano|43.76188|11.21676|
136769|Livorno Baccio|43.76991|11.19547|
136770|Baccio Certaldo|43.77028|11.20814|
136771|Foggini Baccio da Montelupo|43.77112|11.21145|
136772|Torcicoda Sernesi|43.77788|11.21331|
136773|Cavallaccio la Casella|43.77216|11.19061|
136774|Etruria|43.77226|11.19040|
136775|Bezzuoli le Torri|43.77309|11.20715|
136776|Livorno Scuole|43.77395|11.19828|
136777|Lunga Tommasi|43.77418|11.20369|
136778|Martini Lunga|43.77446|11.20061|
136779|Martini Livorno|43.77461|11.19984|
136781|Cavallaccio Martini|43.77626|11.19289|
136782|Martini Mantegna|43.77714|11.19133|
136783|Gubbio|43.78269|11.19851|
136784|Sarti Canova|43.78278|11.18745|
136786|Canova Poderaccio|43.78304|11.18845|
136787|Canova Argin Grosso|43.78348|11.18891|
136788|Parco Dell'argin Grosso|43.78349|11.19582|
136794|Martini San Bartolo a Cintoia|43.77913|11.18806|
136795|Canova Signorelli|43.77966|11.19520|
136796|Bibliotecanova|43.77984|11.19492|
136797|Bassi Martini|43.77697|11.19991|
136798|Signorelli Martini|43.77700|11.19455|
136799|Canova Fedi|43.77722|11.20541|
136801|Signorelli Bramante|43.77733|11.19488|
136802|Canova Giuncoli|43.77818|11.20222|
136803|Canova Chiusi|43.77896|11.19876|
136804|Martini Canova|43.78033|11.18783|
136805|Canova Nigetti|43.78038|11.19272|
136806|Canova Santa Maria a Cintoia|43.78058|11.19242|
136808|Canova Querci|43.78115|11.19046|
136809|Canova Martini|43.78147|11.18981|
136816|Torcicoda Platani|43.77804|11.21312|
136817|Torcicoda Argin Grosso|43.78023|11.21051|
136819|Scuola Pirandello|43.78099|11.19488|
136824|Martini Madonna di Pagano|43.77781|11.19026|
136825|Modigliani Torcicoda|43.77847|11.21129|
136826|Modigliani Ciseri|43.77926|11.20688|
136829|Argin Grosso Ciseri|43.78175|11.20681|
136830|Argin Grosso Fedi|43.78216|11.20355|
136834|Argin Grosso Assisi|43.78265|11.20041|
136883|Dallapiccola|43.78689|11.23371|
136884|Buonsignori|43.78907|11.23356|
136888|Legnaia|43.76949|11.21569|
136889|Pampaloni Corcos|43.77376|11.20885|
136904|Sant'angelo|43.77036|11.21588|
136907|Mariti da Empoli|43.79086|11.23452|
136909|Parcheggio Via della Quiete|43.81014|11.24497|
136920|Baracca Allori|43.79421|11.21004|
136925|Petriolo|43.79512|11.19294|
136928|Del Prete Regina della Pace|43.79635|11.23021|
136929|Nuovo Palazzo di Giustizia|43.79641|11.22168|
136930|Peretola Garibaldi|43.79682|11.19635|
136931|Del Prete Piccagli|43.79689|11.22786|
136933|Magellano Caciolle|43.79774|11.23152|
136937|Firenze Nova|43.79923|11.23548|
136940|Campo Sportivo Rifredi|43.79978|11.23275|
136941|Rifredi FS Vasco De Gama|43.79995|11.23573|
136943|Pratese Michelacci|43.80217|11.18923|
136944|Panciatichi Tre Pietre|43.80225|11.23084|
136946|Piazza Mattei|43.80252|11.23022|
136956|Ikea|43.80702|11.18723|
136960|Baracca Carissimi|43.79077|11.22115|
136962|Baracca Medaglie D'oro|43.79154|11.21825|
136963|Baracca Baracchini|43.79221|11.21594|
136964|Baracca Vecchi|43.79370|11.21113|
136965|Pistoiese Pesciolino|43.79393|11.18577|
136966|Pistoiese Granchio|43.79423|11.18900|
136967|Baracca Gori|43.79510|11.20698|
136968|Maddalena|43.79522|11.23012|
136969|Baracca Quartiere 5|43.79621|11.20403|
136971|Morgagni Dalmazia|43.79740|11.24181|
136973|Pratese di Motrone|43.79830|11.19920|
136974|Alderotti Grocco|43.79865|11.24575|
136976|Morgagni Casa Studente|43.79995|11.24406|
136977|Deposito Peretola|43.80128|11.19006|
136978|Rifredi FS Via Pancaldo|43.80194|11.23402|
136979|Morgagni Careggi|43.80295|11.24553|
136980|Cto T1 Careggi|43.80296|11.24760|
136981|Ponte alle Mosse Doni|43.78398|11.23190|
136982|Doni|43.78518|11.23209|
136983|Panciatichi Perfetti Ricasoli|43.80441|11.22865|
136984|Caccini Panche|43.80472|11.24188|
136985|Gore|43.80544|11.24195|
136988|Niccolò da Tolentino|43.80783|11.24349|
136990|Mariti Buonsignori|43.79073|11.23411|
136991|Regione Toscana|43.79284|11.22198|
136992|Baracca il Barco|43.79302|11.21378|
136993|Filarete Guido da Siena|43.76569|11.21396|
136997|Mariti della Valle|43.79368|11.23706|
136999|Pistoiese Luccio|43.79409|11.18670|
137008|Torre degli Agli Versilia|43.79431|11.21951|
137009|Allori|43.79508|11.21093|
137010|Guidoni Palazzo di Giustizia|43.79545|11.22779|
137012|Guidoni Barsanti|43.79653|11.22621|
137013|Morgagni Cocchi|43.79697|11.24157|
137014|Barsanti del Prete|43.79709|11.22604|
137015|Magellano dei|43.79821|11.23214|
137016|Pratese Faccioli|43.79835|11.19854|
137024|Nobel|43.80642|11.18646|
137025|Fanfani Tre Pietre|43.80649|11.22932|
137036|Leopolda Porta al Prato|43.77804|11.23850|
137037|Porte Nuove Marcello|43.78189|11.23753|
137038|Puccini Manifattura|43.78645|11.22721|
137047|Mariti Ponte di Mezzo|43.79309|11.23627|
137050|Torre degli Agli Novoli|43.79413|11.21921|
137051|Pistoiese Cascine|43.79488|11.19700|
137052|Guidoni Maddalena|43.79518|11.22934|
137056|Torre degli Agli Guidoni|43.79666|11.22213|
137057|Barsanti Guidoni|43.79718|11.22574|
137058|Del Prete Barsanti|43.79718|11.22763|
137060|Magellano Panciatichi|43.80016|11.23302|
137062|Caccini Careggi|43.80406|11.24439|
137064|Rigutini|43.80562|11.23193|
137067|Aselli|43.80802|11.24332|
137068|Marconi Fermi|43.80850|11.18503|
139320|Tmp Scala Rucellai|43.77657|11.24421|
139372|Piazzuola|43.78664|11.27458|
139442|Cimitero San Piero a Ema|43.73750|11.29744|
139443|Chiantigiana Ferrero|43.73954|11.29687|
139444|Museo Gino Bartali|43.74036|11.29358|
139445|Fortini Chiantigiana|43.74044|11.29132|
139446|Chiantigiana Ponte a Ema|43.74143|11.29138|
139447|Fortini Gualdrada|43.74157|11.28894|
139451|Roma Mattei|43.74965|11.32460|
139452|Chiantigiana San Marcellino|43.75088|11.29533|
139453|Chiantigiana Buia|43.75146|11.29609|
139454|Roma Procacci|43.75219|11.31944|
139455|Chiantigiana Impianti Sport|43.75265|11.29723|
139456|Roma I Ponti|43.75271|11.31732|
139457|Roma Volta Gobetti|43.75341|11.31343|
139458|Roma Pieve a Ripoli|43.75381|11.30992|
139459|Rodolico|43.75398|11.30579|
139460|Gobetti Volta Perosi|43.75477|11.31905|
139461|Di Ripoli Spagna|43.75481|11.30253|
139462|Gobetti Volta Granacci|43.75527|11.31791|
139463|Danimarca|43.75560|11.29787|
139464|Cimitero del Pino|43.75569|11.30509|
139467|Datini Erbosa|43.75821|11.28972|
139469|Gran Bretagna Erbosa|43.75966|11.29156|
139471|Salutati Gavinana|43.76238|11.28209|
139473|Baldovini|43.76284|11.27526|
139475|Dalla Chiesa Orlando|43.76501|11.30956|
139476|Serristori Terrazza Marasco|43.76503|11.26347|PMI
139477|Piazza Piave|43.76620|11.26785|
139478|Sella Bellariva|43.76708|11.28519|
139479|Aretina Salandra|43.76743|11.30265|
139480|Benci|43.76746|11.25937|SGC
139481|Aretina Varlungo|43.76767|11.30005|
139482|Rocca Tedalda Aretina|43.76774|11.30344|
139483|Beato Angelico Ghirlandaio|43.76778|11.27685|
139484|Aretina De Nicola|43.76787|11.29810|
139485|Rocca Tedalda Menabrea|43.76804|11.31264|
139486|Beato Angelico Amendola|43.76838|11.27169|
139487|Duca degli Abruzzi|43.76855|11.27030|
139488|Bellariva|43.76867|11.28652|
139489|Rocca Tedalda Spadaro|43.76868|11.31723|
139490|Aretina Loretino|43.76940|11.32352|
139491|San Frediano Cestello|43.76979|11.24344|
139492|Calasso Gignoro|43.77006|11.29857|
139493|Pisana Cinema Universale|43.77128|11.23564|
139494|Salvemini|43.77128|11.26247|
139496|Chiantigiana Ponte a Niccheri|43.73532|11.29689|
139497|Chiantigiana Longo|43.73765|11.29740|
139498|Landucci Fra' Paolo Sarpi|43.77232|11.27846|
139499|Pisana Villa Strozzi|43.77234|11.23012|
139500|Mezzetta Nencioni|43.77244|11.29437|
139501|Campo D'arrigo De Amicis|43.77248|11.28317|
139502|Vecchietti|43.77254|11.25288|DUO
139503|Sant'egidio|43.77256|11.26061|
139504|Lungo L'affrico|43.77283|11.28495|
139505|Santa Maria Maggiore|43.77301|11.25278|DUO
139506|Santa Maria al Pignone|43.77340|11.23541|
139507|Scuole Mezzetta|43.77365|11.29079|
139508|Francavilla|43.77408|11.22407|
139509|Vanni Gaddi|43.77413|11.23264|
139511|Colonna Liceo Michelangiolo|43.77432|11.26550|
139512|Campo D'arrigo Rubieri|43.77453|11.28129|
139513|Segni|43.77504|11.27170|
139514|Malta Costoli|43.77504|11.28408|
139515|Chiantigiana Circolo|43.74042|11.29336|
139516|Mazzini Masaccio|43.77593|11.27480|
139517|Scala Orti Oricellari|43.77649|11.24429|
139518|San Marco Piazza|43.77797|11.25901|SMA
139520|Falcucci Lungo L'affrico|43.77742|11.29011|
139521|San Marco Basilica|43.77810|11.25889|SMA
139522|Chiantigiana della Torre|43.74573|11.29284|
139524|Chiantigiana Diacceto|43.74601|11.29312|
139526|Verga Centro Tecnico Coverciano|43.77814|11.30181|
139527|Sorgane|43.75151|11.30519|
139528|Chiantigiana Scuole|43.75284|11.29720|
139529|Roma Bocci|43.75344|11.31289|
139530|Croce|43.75357|11.30532|
139531|Roma Olmi|43.75387|11.31034|
139532|Boccaccio Compagni|43.79028|11.27312|
139533|Sorgane Piazza Rodolico|43.75410|11.30638|
139534|Badia a Ripoli|43.75587|11.29902|
    """.trimIndent()

    private val RAW_STOPS_1: String = """
139537|Olanda Europa|43.75715|11.29903|
139538|Olanda Francia|43.75731|11.29914|
139539|Piazza Francia|43.75892|11.29948|
139540|Datini Traversari|43.75952|11.28843|
139542|Bisarno|43.76144|11.30259|
139543|Nave a Rovezzano|43.76169|11.30589|
139544|Datini Gualfredotto|43.76162|11.28635|
139545|Salutati Cecchi|43.76225|11.27493|
139547|Cellini Fornace|43.76464|11.26744|PMI
139548|Dalla Chiesa Arno|43.76478|11.31070|
139549|Serristori Demidoff|43.76536|11.25920|
139553|Orlando Dalla Chiesa|43.76640|11.30895|
139555|Aretina Cappugi|43.76723|11.31846|
139556|Panciatichi Dalmazia|43.79738|11.23949|
139557|Panciatichi Pancaldo|43.80153|11.23143|
139558|Panciatichi Fanfani|43.80447|11.22887|
139559|Ricasoli Nuovo Pignone|43.80616|11.22625|
139560|Aretina Monzani|43.76810|11.29568|
139561|Lanza Madonnone|43.76814|11.28478|
139562|Aretina Casaccia|43.76817|11.29650|
139563|Rocca Tedalda Villa Favard|43.76845|11.31610|
139564|Minghetti Rosadi|43.76861|11.28806|
139566|Piagentina Alberti|43.76936|11.28032|
139568|Pescaia di Santa Rosa|43.76986|11.24645|CAR
139569|Vitelli Comparetti|43.76994|11.30078|
139570|Villa Arrivabene|43.77031|11.28088|
139571|Pisana Fra' Diamante|43.77078|11.22101|
139572|Gignoro Pasquali|43.77121|11.29856|
139573|Mezzetta Rajna|43.77136|11.29697|
139575|Landucci da Bisticci|43.77218|11.27855|
139576|Leopardi Gramsci|43.77243|11.27049|BEC
139577|Lungarno di Santa Rosa|43.77259|11.23843|
139578|Scala Santa Maria Novella|43.77343|11.24850|
139579|De Amicis Torretta|43.77305|11.28469|
139580|Santa Maria Nuova|43.77347|11.25906|
139581|Campo D'arrigo Torretta|43.77353|11.28231|
139582|D'annunzio Lungo L'affrico|43.77481|11.28771|
139583|D'annunzio Ramazzini|43.77492|11.28843|
139584|Manni Gignoro|43.77560|11.30076|
139585|Manni D'ancona|43.77571|11.30081|
139586|Salvi Cristiani|43.77613|11.29721|
139587|Manni Martini|43.77654|11.29852|
139588|Pellas|43.80673|11.23625|
139589|Ricasoli Famiglia Benini|43.80752|11.22412|
139593|Roma Agnoletti|43.75073|11.32258|
139594|Roma Fratelli Orsi|43.75198|11.32119|
139595|Roma Robinson|43.75244|11.31880|
139597|Datini Federico D'antiochia|43.75830|11.28973|
139598|Gran Bretagna D'angiò|43.75958|11.29209|
139599|Gran Bretagna Lame|43.75978|11.29624|
139600|Datini Ser Lapo Mazzei|43.76024|11.28782|
139601|Austria|43.76044|11.30062|
139603|Gualfredotto|43.76180|11.28588|
139604|Salutati Ripoli|43.76241|11.27985|
139606|Orsini Michelangiolo|43.76343|11.27261|
139607|Serristori Piazza Poggi|43.76499|11.26294|PMI
139609|Zecca Vecchia Nazionale|43.76659|11.26358|SGC
139610|Lungarno alle Grazie|43.76678|11.25995|SGC
139611|Aretina Bonomi|43.76708|11.30588|
139612|Arnolfo Cimabue|43.76719|11.27310|
139613|Aretina Dalla Chiesa|43.76725|11.31842|
139614|Corso dei Tintori|43.76754|11.25989|SGC
139615|Rocca Tedalda Ripa|43.76784|11.30735|
139616|Aretina Gignoro|43.76785|11.29962|
139617|Piagentina Beato Angelico|43.76787|11.27856|
139618|Rocca Tedalda Stradone|43.76800|11.31121|
139619|Lanza De Sanctis|43.76822|11.28147|
139620|Rocca Tedalda Cappugi|43.76876|11.31887|
139621|Amendola Gioberti|43.76966|11.27117|BEC
139622|Calasso Centro Commerciale|43.76989|11.29864|
139623|Verdi|43.76997|11.26139|SGC
139624|Pisana Sant'angelo|43.77009|11.21661|
139625|Scipione Ammirato|43.77043|11.28060|
139626|Porta San Frediano|43.77063|11.23920|
139627|Vigna Nuova|43.77108|11.24904|CAR
139628|Gignoro Mezzetta|43.77127|11.29847|
139630|Soderini Torrino Santa Rosa|43.77163|11.24146|
139631|Oberdan Campanella|43.77227|11.27504|
139632|Oberdan Bovio|43.77296|11.27485|
139633|Niccolini|43.77298|11.26832|
139634|Rondinella Martini|43.77380|11.29522|
139636|Stazione Via Panzani|43.77414|11.25087|
139637|Mazzini Bovio|43.77454|11.27277|
139638|Pucci Duomo|43.77469|11.25622|DUO
139639|Colonna Liceo Castelnuovo|43.77477|11.26487|
139640|Vanni Rosso Fiorentino|43.77478|11.23001|
139641|Novelli|43.77546|11.29451|
139642|D'annunzio Presidio Asl|43.77552|11.29088|
139643|Colonna Museo Archeologico|43.77604|11.26220|
139644|D'annunzio Salvi Cristiani|43.77633|11.29350|
139645|D'annunzio Falcucci|43.77652|11.29349|
139646|Fanti Cialdini|43.77672|11.28630|
139648|San Marco Vecchio FS|43.78894|11.26772|
139649|Romito Tanucci|43.78990|11.24409|
139650|Massaio Ponte di Mezzo|43.79089|11.23811|
139651|Faentina Palancola|43.79198|11.27031|
139652|Maffei Guinizzelli|43.79211|11.27589|
139653|Corridoni Pisacane|43.79317|11.24173|
139654|Boccaccio Cino da Pistoia|43.79348|11.27405|
139655|Faentina Cuoco|43.79370|11.27206|
139656|Piazza Dalmazia|43.79456|11.23998|
139657|Del Prete Maddalena|43.79564|11.23153|
139658|Del Prete Caciolle|43.79580|11.23155|
139659|Del Garbo T1 Morgagni|43.79820|11.24357|
139660|Steccuto|43.80093|11.23972|
139661|Panche Michelazzi|43.80338|11.24102|
139662|Xi Agosto Scuola Carabinieri|43.80545|11.21643|
139663|Ricasoli Fanfani|43.80641|11.22611|
139664|Ricasoli Petrocchi|43.80784|11.22386|
139665|Stazione Piazza Adua|43.77732|11.24920|SMN
139666|Falcucci Arcolaio|43.77734|11.28995|
139667|Cavour San Marco|43.77766|11.25807|SMA
139668|Della Robbia la Farina|43.77920|11.26873|
139669|Scala Porta al Prato|43.77817|11.24197|
139670|Verga D'orso|43.77847|11.29845|
139671|Xxvii Aprile San Zanobi|43.77915|11.25580|
139672|Duse D'annunzio|43.77887|11.29485|
139673|Xxvii Aprile Santa Reparata|43.77896|11.25605|
139674|Duse Arcolaio|43.77919|11.29167|
139675|Duse Lungo L'affrico|43.77938|11.29157|
139676|Porte Nuove Belfiore|43.77963|11.24014|
139677|Indipendenza Xxvii Aprile|43.77994|11.25382|
139678|Manni Gelli|43.77694|11.29786|
139679|Gennarelli|43.77776|11.27825|
139680|Manni D'annunzio|43.77795|11.29548|
139681|Verga Gignoro|43.77807|11.30123|
139682|Duse Verga|43.77863|11.29494|
139684|Masaccio Giambologna|43.77912|11.27260|
139685|Indipendenza Nazionale|43.77923|11.25401|
139686|D'annunzio Fontebuoni|43.77985|11.29660|
139687|Ponte alle Mosse Leopolda|43.77944|11.23821|
139688|D'annunzio Papini|43.77983|11.29682|
139689|Campo D'arrigo Sette Santi|43.78022|11.27581|
139690|D'annunzio da Maiano|43.78116|11.29970|
139691|Sette Santi Dupré|43.78117|11.27928|
139692|Mille Sette Santi|43.78130|11.27819|
139693|D'annunzio Poggio Gherardo|43.78131|11.30732|
139694|D'annunzio Ponte a Mensola|43.78154|11.30843|
139695|Ponte alle Mosse Marcello|43.78237|11.23484|
139696|Saffi|43.78274|11.28103|
139697|Lorenzo il Magnifico Strozzi|43.78279|11.25345|
139698|Savonarola Giacomini|43.78280|11.26645|
139699|Indipendenza Ridolfi|43.78003|11.25391|
139700|Conti|43.78025|11.26880|
139701|Ficino|43.78093|11.26841|
139702|D'annunzio del Ninfale|43.78096|11.30312|
139703|Cascine Piazzale Kennedy|43.78105|11.21863|
139704|D'annunzio Buontalenti|43.78137|11.32000|
139705|Mille Cairoli|43.78177|11.27712|
139707|D'annunzio Mezzaratta|43.78074|11.31421|
139708|Mille Stadio|43.78078|11.27894|
139709|D'annunzio Centro Tecnico|43.78091|11.30323|
139710|D'annunzio Mosca|43.78104|11.31971|
139711|D'annunzio dei Ceci|43.78130|11.31585|
139712|Cento Stelle De Amicis|43.78155|11.29088|
139713|Fanti Calatafimi|43.78160|11.28671|
139714|Carra Scarlatti|43.78171|11.23837|
139715|San Gervasio Carnesecchi|43.78202|11.28121|
139716|Savonarola della Mirandola|43.78240|11.26717|
139717|Cento Stelle Calatafimi|43.78260|11.28766|
139718|Cascine Visarno|43.78336|11.22223|
139719|Pier Capponi Libertà|43.78338|11.26378|LIB
139720|Martiri Foibe T1 Strozzi|43.78355|11.25230|
139721|Giacomini|43.78356|11.26501|
139722|Cascine Istituto Agrario|43.78361|11.22228|
139723|Bronzetti|43.78387|11.28876|
139724|Libertà|43.78433|11.26084|LIB
139725|Nicolodi|43.78460|11.28558|
139726|Romito Cosseria|43.78465|11.24713|
139727|Romito Baldinucci|43.78522|11.24687|
139728|Volta Piazzuola|43.78523|11.27306|
139729|Fortezza T1 Strozzi|43.78315|11.25242|
139730|Mille Marconi|43.78377|11.27337|
139731|Mille Pacinotti|43.78411|11.27300|
139732|Piazza San Iacopino|43.78413|11.23990|
139733|Baldesi|43.78451|11.28260|
139734|Lorenzo il Magnifico Libertà|43.78465|11.26070|LIB
139735|Ponte All'asse|43.78466|11.24041|
139736|Settignano|43.78296|11.32160|
139737|San Gervasio Antonelli|43.78314|11.28430|
139738|Toselli Bellini|43.78348|11.23498|
139739|Spadolini T1 Strozzi|43.78384|11.25044|
139741|Ponte alle Mosse Puccini|43.78527|11.22959|
139742|Mille Passavanti|43.78544|11.27028|
139743|Cascine Paisiello|43.78571|11.22555|
139744|Piazza Puccini|43.78608|11.22815|
139745|Tartini Cascine|43.78634|11.22569|
139746|Tartini Puccini|43.78638|11.22600|
139747|Tartini Manifattura|43.78726|11.22255|
139748|Borghini|43.78728|11.26895|
139749|Bonaini Romito|43.78739|11.24652|
139750|Boito Pergolesi|43.78751|11.22036|
139751|Romito Richa|43.78756|11.24525|
139752|Manifattura Tabacchi|43.78596|11.22559|
139753|Firenzuola|43.78698|11.27018|
139754|Corsica Gordigiani|43.78753|11.23983|
139755|Corsica Circondaria|43.78768|11.23983|
139756|Madonna della Querce|43.78801|11.27230|
139757|Boito|43.78805|11.21885|
139759|Pergolesi Tartini|43.78764|11.22079|
139762|Aretina Sant'andrea|43.76915|11.32371|
139763|Caracciolo Sercambi|43.78921|11.27124|
139764|Maffei Fra' Guittone|43.79068|11.27480|
139765|Neri T1 Leopoldo|43.79083|11.24628|
139766|Ponte di Mezzo Marignolli|43.79200|11.23653|
139767|Del Prete Guidoni|43.79432|11.23372|
139768|Celso|43.79478|11.24547|
139769|Firenze T2 Guidoni|43.79999|11.20837|
139770|Rifredi FS Fantoni|43.79987|11.23706|
139772|Chiantigiana da Feltre|43.74019|11.29555|
139773|Panche delle Gore|43.80535|11.24101|
139774|Comando Carabinieri Castello|43.80730|11.21889|
139775|Caruso|43.80754|11.23884|
139776|Roma Rodolico|43.75407|11.30854|
139779|Gran Bretagna Kyoto|43.75978|11.29566|
139780|Gran Bretagna Portogallo|43.76012|11.29892|
139781|Gran Bretagna Kiev|43.76019|11.29932|
139784|Chiantigiana Borgo Sani|43.72619|11.29291|
139785|Antella|43.72645|11.32168|
139786|Orsini Ferrucci|43.76358|11.27237|
139787|Cellini Ferrucci|43.76397|11.27020|
139788|Serristori Grazie|43.76550|11.25877|
139789|Pecori Giraldi|43.76586|11.27043|
139790|Orlando Aretina|43.76597|11.30899|
139791|Zecca Vecchia Cavalleggeri|43.76644|11.26405|SGC
139792|Sella Campofiore|43.76668|11.27841|
139793|Chiantigiana Bartolini|43.72649|11.29320|
139794|Sella De Sanctis|43.76692|11.28253|
139795|Arnolfo Orcagna|43.76694|11.27520|
139796|Amendola Arnolfo|43.76711|11.27138|
139797|Ripa Rocca Tedalda|43.76743|11.30932|
139798|Aretina De Gasperi|43.76828|11.29341|
139799|Aretina Mari|43.76857|11.29178|
139800|Aretina Minghetti|43.76877|11.28983|
139802|San Frediano Serragli|43.76916|11.24589|CAR
139803|Brigate Partigiane Torricella|43.72924|11.31702|
139804|Di Antella Torricella|43.73007|11.31541|
139805|Di Antella 05|43.73137|11.31067|
139806|Di Antella 06|43.73144|11.31069|
139807|Agnolo|43.76992|11.26595|
139808|Ospedale Annunziata|43.73228|11.30558|
139809|Osma Parcheggio|43.73246|11.30534|
139810|Di Antella Ponte a Niccheri|43.73325|11.29902|
139811|Chiantigiana Belmonte|43.73380|11.29697|
139812|Mattonaia|43.77319|11.26886|
139813|Malta Fanti|43.77487|11.28372|
139814|Rondinella Frullani|43.77517|11.29212|
139815|D'annunzio Rondinella|43.77554|11.29144|
139816|Stazione Scalette|43.77542|11.24801|SMN
139817|Colonna Pergola|43.77551|11.26313|
139818|Malta Toti|43.77596|11.28170|
139819|Campo D'arrigo Puccioni|43.77614|11.27979|
139820|Malta Puccioni|43.77629|11.28099|
139822|Fanti Piscina Costoli|43.77647|11.28586|
139823|Fanti Stadio Ridolfi|43.77818|11.27887|
139824|Verga Tozzi|43.77859|11.29795|
139826|Boccaccio Calandrino|43.78856|11.27080|
139827|Milanesi|43.78994|11.24526|
139828|Faentina Ponte alle Riffe|43.79063|11.26858|
139829|Massaio Corsica|43.79083|11.23846|
139830|Caracciolo Rimbotti|43.79098|11.27314|
139831|Ponte di Mezzo Mariti|43.79241|11.23648|
139832|Cuoco|43.79374|11.27286|
139833|Del Prete Terzolle|43.79437|11.23389|
139834|Madonnina del Grappa|43.80011|11.24044|
139835|Panche Ragazzi del '99|43.80324|11.24093|
139836|Locchi|43.80494|11.23749|
139837|Nuova Scuola Carabinieri|43.80565|11.21649|
139838|Di Antella Peruzzi|43.72806|11.32016|
139839|Chiantigiana Alighieri|43.72808|11.29506|
139840|Brigate Partigiane Giardini|43.72812|11.31936|
139841|Chiantigiana Campigliano|43.72879|11.29558|
139842|Di Antella Pertini|43.72951|11.31730|
139843|Di Antella Romanelli|43.73027|11.31509|
139844|Fratelli Rosselli|43.77923|11.24413|
139845|D'annunzio Buonarroti|43.78016|11.31831|
139846|Beslan T1 Fortezza|43.78022|11.24961|FOR
139847|D'annunzio Scuole|43.78061|11.31775|
139848|Stazione Montelungo|43.78073|11.24667|FOR
139849|D'annunzio Pirandello|43.78123|11.29992|
139850|Fanti Cerreti|43.78134|11.28688|
139852|Vasari|43.78202|11.27098|
139853|Don Giovanni Verità|43.78218|11.29209|
139854|Cascine Scuola di Agraria|43.78233|11.21991|
139855|Benedetto Marcello|43.78250|11.23944|
139856|Fra' Bartolommeo Matteotti|43.78278|11.26356|LIB
139857|Poliziano|43.78399|11.25651|
139858|Pacinotti Volta|43.78447|11.27314|
139859|Mille Deposito At|43.78475|11.27153|
139860|Toselli Veracini|43.78552|11.23113|
139861|Volta Cure|43.78665|11.26974|
139862|Tartini Passerella|43.78728|11.22276|
139864|Di Antella Belmonte|43.73321|11.29898|
139865|Chiantigiana Dell'antella|43.73527|11.29673|
140033|Bottai Parcheggio|43.72562|11.22497|
140035|Due Strade Gelsomino|43.74958|11.23558|
140036|Gelsomino Grecchi|43.75033|11.23968|
140037|San Gaggio Due Strade|43.75191|11.23795|
140038|PO Palagi Villa Margherita|43.75566|11.27150|
140039|San Gaggio Mascagni|43.75594|11.24003|
    """.trimIndent()

    private val RAW_STOPS_2: String = """
140040|Presidio Ospedaliero Palagi|43.75597|11.27254|
140041|Machiavelli Via del Tivoli|43.75684|11.24822|
140042|Michelangiolo Pietro Tacca|43.75740|11.27069|
140043|San Gaggio da Castiglione|43.75757|11.24075|
140044|Michelangiolo Campo Assi|43.75878|11.26936|
140045|Galileo Monte alle Croci|43.75971|11.26310|
140046|Porta Romana|43.76069|11.24146|PRO
140047|Petrarca Porta Romana|43.76124|11.24137|PRO
140048|Piazzale San Miniato|43.76231|11.26520|PMI
140049|Petrarca Monti|43.76325|11.24098|
140050|Serragli Campuccio|43.76536|11.24430|
140051|Santo Spirito|43.76531|11.24769|
140053|Piazza Tasso|43.76696|11.24044|
140054|Frescobaldi|43.76840|11.24997|
140055|Ariosto Aleardi|43.76898|11.23937|
140056|Aleardi Monte Oliveto|43.76959|11.23525|
140057|Sant'onofrio|43.77081|11.24215|
140059|Sanzio|43.77110|11.23316|
140060|Studio|43.77238|11.25685|DUO
140061|Curtatone|43.77375|11.24201|
140062|Palazzuolo|43.77402|11.24584|
140063|Santa Lucia|43.77472|11.24351|
140064|Rucellai|43.77567|11.24271|
140065|Due Strade Senese|43.74980|11.23564|
140066|Gelsomino Due Strade|43.75031|11.23919|
140067|San Gaggio Scuole|43.75196|11.23818|
140068|Galileo San Leonardo|43.75483|11.25136|
140069|Machiavelli da Castiglione|43.75665|11.24773|
140070|San Gaggio Sant'ilario|43.75753|11.24061|
140071|Michelangiolo Palagi|43.75764|11.27107|
140072|Machiavelli Michele di Lando|43.75895|11.24759|
140073|Machiavelli Bobolino|43.75919|11.24802|
140074|Romana Boboli|43.76338|11.24482|
140075|Petrarca Casone|43.76407|11.24109|
140076|Piazza San Felice|43.76496|11.24789|
140077|Mozzi|43.76507|11.25826|
140078|Pratolini|43.76702|11.24012|
140079|Sant'agostino|43.76735|11.24598|
140080|Guicciardini Carraia|43.76951|11.24725|CAR
140081|Piazza Beccaria|43.77072|11.27033|BEC
140083|Piazza D'ognissanti|43.77206|11.24487|
140084|Roma Duomo|43.77257|11.25440|DUO
140085|Senese Certosa|43.73058|11.22338|
140086|Senese Ponte Bailey|43.73085|11.22358|
140087|Guido Rossa|43.73190|11.25731|
140088|Certosa di Firenze|43.73223|11.22415|
140089|Rotonda Barbetti|43.77471|11.24275|
140090|Il Prato Barbetti|43.77496|11.24241|
140091|Cappelle Medicee|43.77508|11.25286|
140092|Piazza di San Lorenzo|43.77518|11.25483|DUO
140093|Il Prato|43.77526|11.24207|
140094|Ponte a Iozzi|43.73471|11.25588|
140095|Volterrana Galluzzo|43.73609|11.22330|
140096|Acciaioli Galluzzo|43.73611|11.22470|
140097|Acciaioli Senese|43.73662|11.22497|
140098|Firenze Stazione SMN|43.77607|11.24992|SMN
140099|Silvani Val D'ema|43.73731|11.22931|
140100|Silvani Monna Data|43.73756|11.23102|
140101|Silvani Migliorini|43.73814|11.23386|
140102|Senese Volterrana|43.73848|11.22461|
140103|Senese Biblioteca Galluzzo|43.73888|11.22437|
140104|Silvani San Felice a Ema|43.73900|11.23766|
140105|Silvani Campi Lunghi|43.73915|11.24091|
140106|Cave di Monteripaldi Arcetri|43.73955|11.24939|
140107|Senese delle Bagnese|43.74164|11.22489|
140108|Cascine del Riccio|43.73387|11.25516|
140109|Senese Torrente Ema|43.73413|11.22487|
140110|Vittorio Emanuele Stibbert|43.79218|11.25182|
140111|Acciaioli Silvani|43.73649|11.22543|
140112|Cave di Monteripaldi Mulino|43.73825|11.24629|
140113|Cave di Monteripaldi Silvani|43.73829|11.24594|
140114|Silvani Vecchia Pozzolatico|43.73898|11.23799|
140115|Cave di Monteripaldi Fiume Ema|43.73926|11.24873|
140116|Senese I Rossi|43.74507|11.22785|
140117|Senese Orsini|43.74720|11.23067|
140118|Di San Domenico Donati|43.79257|11.28677|
140119|Di San Domenico Frullino|43.79288|11.28685|
140120|Vittorio Emanuele Poggetto|43.79321|11.24804|
140121|Bolognese di Montughi|43.79447|11.26121|
140122|Di San Domenico Colline|43.79663|11.28631|
140123|Santo Stefano in Pane|43.79869|11.24179|
140124|Di San Domenico Piazzuola|43.79884|11.28506|
140125|Faentina Dall'ongaro|43.79946|11.27589|
140126|Di San Domenico Istituto Europeo|43.80066|11.28540|
140127|Angelico da Maiano|43.80093|11.29841|
140128|Mantellini Bocklin|43.80100|11.29357|
140129|Fabiani Allende|43.80184|11.22268|
140130|Angelico Monte Ceceri|43.80360|11.29419|
140132|Bolognese di Careggi|43.80382|11.26962|
140133|Ponte alla Badia Roccettini|43.80402|11.27889|
140134|Ponte alla Badia Salviati|43.80415|11.27886|
140135|Giuliani Scuola Minzoni|43.80429|11.23444|
140136|Giuliani Locchi|43.80434|11.23450|
140137|Pieraccini Pronto Soccorso|43.80472|11.24817|
140138|La Lastra|43.80653|11.27439|
140139|Bolognese la Lastra|43.80658|11.27474|
140141|Di San Domenico Curvone|43.79524|11.28412|
140142|Cappuccini|43.79573|11.25093|
140143|Faentina il Cionfo|43.79634|11.27326|
140145|Faentina Pietrafitta|43.79764|11.27423|
140146|Bolognese San Marco Vecchio|43.79893|11.26368|
140147|Faentina Salviati|43.79931|11.27525|
140148|Rifredi FS Steccuto|43.80098|11.23811|
140149|Bolognese Poggiolino|43.80178|11.26766|
140150|Giuliani Ragazzi del 99|43.80191|11.23737|
140154|Bottai Colle Ramole|43.72580|11.22481|
140155|Gelsomino Poggio Imperiale|43.75201|11.24418|
140156|Galileo Forte di Belvedere|43.75492|11.25211|
140157|Galileo Machiavelli|43.75579|11.25044|
140158|Galileo Torricelli|43.75604|11.25045|
140159|Galileo Carraia|43.75713|11.25713|
140160|Galileo Giramontino|43.75727|11.25743|
140161|Imperiale Farinata Uberti|43.75727|11.24339|
140162|Imperiale da Castiglione|43.75785|11.24314|
140163|Galileo Passo All'erta|43.75807|11.26123|
140164|Michelangiolo di Gattaia|43.75857|11.26906|
140165|Piazzale il David|43.76252|11.26489|PMI
140166|Michelangiolo Bastioni|43.76308|11.27185|
140167|Pitti|43.76609|11.25023|
140168|Magliabechi|43.76805|11.26160|SGC
140169|Galleria degli Uffizi|43.76856|11.25667|
140170|Aleardi Burchiello|43.76867|11.23697|
140171|Ariosto Dell'orto|43.76884|11.23958|
140172|Piazza Sauro|43.76934|11.24662|CAR
140173|Pieraccini Parcheggio|43.80519|11.24864|
140175|Famiglia Benini Olmatello|43.80552|11.21891|
140176|Faentina Ponte alla Badia|43.80699|11.28023|
140177|Giuliani del Greco|43.80852|11.23373|
140178|Sestese Giuliani|43.81054|11.23225|
140179|Pieraccini Oblate|43.81062|11.24985|
140180|Pieraccini Careggi|43.81104|11.25005|
140181|Faentina delle Palazzine|43.81529|11.29026|
140182|Bolognese Bivio|43.81629|11.28002|
140183|Polo Scientifico Madonna del Piano|43.81647|11.20286|
140184|Polo Scientifico Incubatore|43.81669|11.20231|
140185|Sestese Castello FS|43.81816|11.22269|
140186|Bolognese dei Massoni|43.81845|11.28146|
140187|Sestese di Bellagio|43.81858|11.22233|
140188|Bolognese 7|43.81861|11.28166|
140189|Polo Scientifico Fisica Nucleare|43.81904|11.19507|
140190|Dell'osmannoro Polo Scientifico|43.81908|11.18882|
140191|Polo Scientifico Dipartimento Fisica|43.81987|11.19324|
140192|Bolognese Viuccia|43.82018|11.28293|
140193|Polo Scientifico Plesso Aule|43.82091|11.19229|
140194|Polo Scientifico Dipartimento Chimica|43.82095|11.19321|
140195|Pasolini Polo Scientifico|43.82129|11.20445|
140196|Pasolini Neruda|43.82186|11.20350|
140197|Gramsci Termine|43.82199|11.21970|
140198|Gramsci Ragionieri|43.82223|11.21973|
140199|Neruda Mille|43.82382|11.20256|
140200|Gramsci Leoncavallo|43.82438|11.21661|
140211|Ghibellina Pepi|43.77002|11.26252|SGC
140212|Pepi|43.77034|11.26295|
140213|Proconsolo|43.77184|11.25789|
140214|Oriuolo Duomo|43.77249|11.25863|
140215|Giovanni della Casa|43.77268|11.22983|
140216|Olio Duomo|43.77299|11.25404|DUO
140217|Solferino|43.77538|11.24004|
140218|La Gora|43.73260|11.21725|
140219|Silvani Borghetto|43.73811|11.23331|
140220|Silvani Poggiobello|43.73921|11.24104|
140221|Senese le Romite|43.74100|11.22445|
140222|Senese Cimitero Evangelico|43.74720|11.23036|
140223|Bolognese Villa Triste|43.79233|11.26124|
140224|Giuliano da Maiano|43.79409|11.30424|
140225|Mercati|43.79477|11.24887|
140226|Faentina Confalonieri|43.79614|11.27320|
140227|Di San Domenico Camerata|43.79622|11.28643|
140228|Cave di Maiano|43.79682|11.30776|
140229|Scuola di Ingegneria|43.79745|11.25402|
140230|Accademia del Cimento Barsanti|43.79830|11.22462|
140231|Bolognese la Pietra|43.79835|11.26292|
140232|Accademia del Cimento Campani|43.79850|11.22477|
140233|Di San Domenico Presidio Asl|43.79905|11.28525|
140234|Rifredi FS Giuliani|43.79944|11.23899|
140235|Accademia del Cimento Artom|43.79968|11.22260|
140236|Mantellini San Domenico|43.80130|11.29093|
140237|Bolognese Villa Finaly|43.80145|11.26748|
140238|Giuliani Corsi|43.80262|11.23663|
140239|Famiglia Benini Allende|43.80538|11.21887|
140240|Faentina Chilometro 5|43.80831|11.28298|
140241|Pieraccini Cosimo il Vecchio|43.80957|11.25046|
140242|Ospedale Pediatrico Meyer|43.81006|11.25030|
140243|Faentina Ferrovia|43.81181|11.28561|
140244|Piazza Giovanni Meyer|43.81302|11.25101|
140245|Sestese Undici Agosto|43.81435|11.22785|
140246|Sestese Crocetta|43.81441|11.22795|
140247|Sestese Bechi|43.81659|11.22489|
140248|Pasolini Gandhi|43.81969|11.20743|
140249|Pasolini Centro Commerciale|43.82003|11.20692|
140250|Pian di Mugnone Faentina|43.82300|11.29847|
140251|Neruda Pasolini|43.82363|11.20235|
140252|Gramsci Costituzione|43.82370|11.21775|
140253|Bolognese Strada Statale 65|43.82396|11.28491|
140260|Pieraccini Piastra|43.80730|11.24996|
140262|Faentina Mugnone|43.80834|11.28294|
140263|Bolognese Vecchia la Lastra|43.80845|11.27523|
140265|Bolognese Nuova di Monterinaldi|43.81032|11.28156|
140266|Bolognese Vecchia Spedaluzzo|43.81118|11.27430|
140267|Faentina Calderaio|43.81186|11.28552|
140268|Bolognese Nuova Biondetti|43.81282|11.28371|
140269|Bolognese Vecchia Concezione|43.81368|11.27665|
140270|Faentina Fonte Lucente|43.81511|11.28987|
140271|Bolognese Anffas|43.81661|11.28031|
140272|Pasolini Termine|43.81770|11.21099|
140273|Polo Scientifico Cnr|43.81780|11.20012|
140274|Pian di Mugnone Primo Maggio|43.81918|11.29469|
140275|Pian di Mugnone Repubblica|43.81970|11.29504|
140276|Sestese Termine|43.82042|11.22065|
140277|Pian di Mugnone il Farneto|43.82315|11.29840|
140278|Bolognese Chilometro 8|43.82404|11.28497|
140289|Mazzini Repetti|43.77611|11.27500|
140290|Cavour Palazzo Medici|43.77614|11.25684|
140291|Vittorio Veneto|43.77629|11.23749|
140292|Leopolda T1 Porta al Prato|43.77731|11.23902|
140293|Masaccio Artisti|43.78170|11.27005|
140294|Marconi Caselli|43.78361|11.27690|
140295|Marconi San Gervasio|43.78417|11.28180|
140296|Volta Cocchi|43.78574|11.28025|
140297|Don Minzoni Giordano|43.78601|11.26747|
140298|Don Minzoni Pascoli|43.78618|11.26755|
140299|Pascoli Mafalda di Savoia|43.78634|11.26542|
140300|Edison Volta|43.78664|11.28238|
140301|Bolognese Ponte Rosso|43.78671|11.26234|
140302|Lami T1 Statuto FS|43.78770|11.25044|
140303|Circondaria Corsica|43.78962|11.24081|
140304|Di San Domenico Gianni|43.79018|11.28677|
140305|Villaggio Forlanini|43.79106|11.23043|
140333|Stazione Orti Oricellari|43.77647|11.24592|SMN
140335|T1 Cascine - Carlo Monni|43.77795|11.23095|
140337|Masaccio Botticelli|43.78427|11.26744|
140338|Venti Settembre Ruffini|43.78496|11.25657|
140339|Redi T2 Ponte All'asse|43.78551|11.24123|
140340|Puccinotti|43.78654|11.25911|
140341|Trento Orti di Parnaso|43.78894|11.26048|
140342|Villa il Salviatino|43.78940|11.29894|
140343|Circondaria Alta Velocità|43.78953|11.24084|
140344|Salviatino Lucciole|43.78956|11.29931|
140345|Fabbroni Bigozzi|43.78958|11.25485|
140346|Fabbroni Pagnini|43.79037|11.25096|
140348|Cironi|43.79125|11.24276|
140368|Olmi Shelley|43.77995|11.22495|
140369|La Marmora T2|43.78104|11.26192|
140370|Olmi Galoppo|43.78142|11.22134|
140371|Ippodromo del Visarno|43.78171|11.22082|
140372|Pier Capponi Valori|43.78193|11.26517|
140373|Sirtori|43.78238|11.29078|
140374|Marconi Dupré|43.78324|11.27582|
140375|Marconi Mossotti|43.78395|11.27953|
140376|Salviatino|43.78478|11.29399|
140377|Volta Aldini|43.78487|11.27811|
140378|Ponte Rosso|43.78497|11.26205|LIB
140379|Ruffini|43.78522|11.25597|
140380|Volta Ferraris|43.78599|11.28099|
140381|Venti Settembre Ponte Rosso|43.78618|11.26131|LIB
140382|Venti Settembre Orticoltura|43.78621|11.26142|LIB
140383|Piazza Edison|43.78692|11.28351|
140384|Maragliano Busoni|43.78771|11.23265|
140385|Pagnini Fabbroni|43.78995|11.25130|
140405|Gelsomino Magalotti|43.75221|11.24422|
140406|San Gaggio Castelli|43.75507|11.23992|
140407|Galileo Erta Canina|43.75784|11.26044|
140408|Galileo San Miniato|43.76024|11.26407|
140409|Calza Romana|43.76107|11.24226|PRO
140410|Calza Serragli|43.76117|11.24205|PRO
140411|Michelangiolo San Miniato|43.76127|11.26823|
140412|Michelangiolo Camping|43.76134|11.26894|
140413|Michelangiolo Ferrucci|43.76295|11.27229|
140414|Torrigiani Chiesa Luterana|43.76570|11.25770|
140415|Santa Maria Soprarno|43.76672|11.25527|
140416|Bardi|43.76687|11.25464|
140417|Serragli Santa Monaca|43.76736|11.24545|
140418|Borgo San Iacopo|43.76765|11.25238|
140419|Piazza Piattellina|43.76859|11.24299|
140420|Malborghetto|43.76971|11.26560|
140421|Condotta|43.77022|11.25554|
140422|Porta Rossa|43.77022|11.25367|
140423|Ghibellina Bargello|43.77059|11.25812|
140424|Piazza Annigoni|43.77086|11.26763|
140425|Piazza della Repubblica|43.77133|11.25358|
140426|Volterrana Ponte Bailey|43.73415|11.22070|
140427|Volterrana Ema|43.73424|11.22071|
140428|Vittorio Emanuele Giorgini|43.79234|11.25164|
140429|Bolognese Fanciullacci|43.79246|11.26136|
140430|Forlanini Polo Scienze Sociali|43.79331|11.23204|
140431|Forlanini Guidoni|43.79344|11.23231|
140432|Bolognese Trieste|43.79352|11.26126|
140433|Maiano|43.79409|11.30410|
140434|Massaia|43.79492|11.25347|
140435|Di San Domenico da Todi|43.79546|11.28384|
140436|Santo Stefano Cesalpino|43.79871|11.24134|
140437|Matteucci|43.80037|11.22255|
140438|Mantellini da Maiano|43.80086|11.29340|
140439|Di San Domenico della Badia|43.80128|11.28556|
140445|Fabiani Mercafir|43.80149|11.22273|
140446|Angelico Regresso|43.80178|11.29818|
140447|Mantellini Vecchia Fiesolana|43.80249|11.29013|
140448|Angelico Ferruzzi|43.80334|11.29450|
140449|Bolognese il Cionfo|43.80392|11.27024|
140450|Faentina Manzolo|43.80633|11.28013|
    """.trimIndent()

    private val RAW_STOPS_3: String = """
140451|Fiesole Piazza Mino|43.80689|11.29238|
140452|Pieraccini Monna Tessa|43.80740|11.25019|
140453|Famiglia Benini Ricasoli|43.80785|11.22227|
140454|Famiglia Benini Petrocchi|43.80800|11.22256|
140455|Giuliani Spinucci|43.80805|11.23382|
140456|Bolognese Nuova la Lastra|43.80831|11.27809|
140462|Borgo Ognissanti|43.77339|11.24432|
140488|Olmi Fonte di Narciso|43.77969|11.22522|
140489|Della Robbia Artisti|43.78046|11.26753|
140490|Santa Caterina D'alessandria|43.78225|11.25640|
140491|Fra' Bartolommeo Capponi|43.78283|11.26384|LIB
140493|Gasperi Antonelli|43.78339|11.28423|
140494|Marconi Carnesecchi|43.78369|11.27824|
140495|Volta Galvani|43.78438|11.27575|
140496|Righi Ojetti|43.78516|11.29304|
140497|Righi Salviatino|43.78527|11.29313|
140499|Parterre|43.78635|11.26420|
140500|Edison Righi|43.78687|11.28401|
140501|Bolognese Pellegrino|43.78722|11.26252|
140502|Di San Domenico Edison|43.78820|11.28570|
140503|Bonaini T1 Statuto FS|43.78897|11.24813|
140504|Fabbroni Gioia|43.78963|11.25405|
140506|Di San Domenico Palmerino|43.79063|11.28705|
140507|Forlanini Rastrelli|43.79144|11.23063|
140515|Sestese Sodo|43.81044|11.23276|
140517|Faentina Castagneto|43.81283|11.28701|
140518|Sestese Accademia Crusca|43.81607|11.22570|
140519|Pian di Mugnone Polveriera|43.81664|11.29297|
140520|Pian di Mugnone Circolo|43.81668|11.29284|
140521|Polo Scientifico Dipartimento Agraria|43.81785|11.19764|
140522|Pasolini Frilli|43.81793|11.21056|
140523|Dell'osmannoro Consorzio Agrario|43.81877|11.18863|
140524|Bolognese Santa Lucia|43.82032|11.28286|
140525|Gramsci Quinto Basso|43.82442|11.21684|
140605|Poccianti Macchiaioli|43.75625|11.19733|
140606|Turri Foscolo|43.75758|11.18573|
140615|Incontri Poggio Secco|43.80363|11.25624|
140616|Villa la Selva|43.80561|11.25521|
140620|Di Careggi Incontri|43.80912|11.26435|
140621|Di Careggi Cosimo il Vecchio|43.81068|11.25648|
140623|Dei Massoni Santa Maria Maddalena|43.81097|11.26119|
140625|Pergolino Cto|43.80248|11.24797|
140626|Villa Ulivella|43.80329|11.24957|
140627|Villa I Glicini|43.80405|11.25023|
140630|Oblate Pieraccini|43.81218|11.24825|
140632|Dei Massoni delle Ballodole|43.81302|11.26542|
140633|Gore Terzolle|43.81372|11.24799|
140634|Gore Loggia dei Bianchi|43.81489|11.24876|
140640|Villa le Rose|43.80763|11.25322|
140642|Villa la Meridiana|43.80874|11.25486|
140643|Dei Massoni Incontri|43.80891|11.26097|
140646|Cosimo il Vecchio di Careggi|43.81039|11.25671|
140649|Alfieri|43.75574|11.18739|
140662|Pestalozzi dei Rossi|43.76403|11.18934|
140664|Nenni Centro Commerciale|43.76406|11.19666|
140665|Nenni Stradone|43.76412|11.19880|
140666|Codignola T1 Nenni|43.76438|11.19590|
140670|Pestalozzi Romero|43.76519|11.18756|
140672|Romero|43.76532|11.18673|
140706|Incontri del Pergolino|43.80264|11.25407|
140720|Villa Cancelli|43.80702|11.26113|
140723|Di Careggi Bolognese|43.80761|11.26674|
140735|Dei Massoni di Careggi|43.81026|11.26165|
140739|Dei Massoni I Fraticini|43.81297|11.26817|
140742|Dei Massoni Concezione|43.81454|11.27211|
140748|Dei Massoni Bolognese Vecchia|43.81602|11.27967|
140749|Dei Massoni Bolognese|43.81683|11.27666|
140751|Dei Rossi|43.75614|11.18783|
140753|Amendola di San Giusto|43.75931|11.19838|
140754|Scuola Spinelli|43.75981|11.19217|
140757|Scuola Campana|43.76158|11.19131|
140767|Pisana di Ugnano|43.76673|11.18759|
140768|Pisana dei Rossi|43.76676|11.18794|
140784|Piombino|43.77222|11.19677|
140826|Stradone T1 Nenni|43.76266|11.19773|
140831|Pestalozzi Frazzi|43.76533|11.18743|
140836|Pisana Ponte a Greve|43.76804|11.19132|
140859|Delle Masse Viuzzo|43.81743|11.24939|
140860|Delle Masse Nuova del Mulino|43.81911|11.25102|
140861|Delle Masse Via di Serpiolle|43.82029|11.25343|
140863|Delle Masse Circolo|43.82229|11.25525|
140878|Baracca Tagliaferri|43.79185|11.21757|
140890|Delle Masse Collina|43.81912|11.25099|
140892|Delle Masse Serpiolle|43.82019|11.25331|
140895|Delle Masse San Lorenzo|43.82195|11.25482|
140896|Serpiolle|43.82335|11.25641|
140974|Alderotti del Garbo|43.79852|11.24556|
140980|Poccianti Ballerini|43.75625|11.19703|
140988|Panciatichi Rifredi FS|43.79920|11.23524|
140989|Palagi T1 Careggi|43.80273|11.24740|
140991|Villa Aurora|43.80483|11.25163|
140992|Bartolommei Incontri|43.80539|11.25847|
140996|Di Careggi dei Massoni|43.80882|11.26176|
140999|Di Careggi Meyer|43.81168|11.25322|
141000|Dei Massoni Convento|43.81202|11.26391|
141001|Oblate delle Gore|43.81225|11.24804|
141003|Gore Oblate|43.81366|11.24784|
141006|Gore Cappelle del Commiato|43.81488|11.24882|
141008|Delle Masse delle Gore|43.81746|11.24931|
141014|Stradone Ronco Lungo|43.76145|11.19970|
141019|Stradone Parcheggio|43.76287|11.19784|
141021|Prati Rialdoli|43.76417|11.18536|
141115|Matteotti Paoli|43.75354|11.19022|
141118|Aleardi Piave|43.75459|11.18830|
141169|Cioppi|43.75224|11.18712|
141170|San Bartolo Benini|43.75286|11.18565|
141172|Matteotti Alighieri|43.75362|11.19048|
141173|Piazza Matteotti|43.75408|11.19033|
141243|Marconi Dante|43.75433|11.19253|
141265|Pistoiese Cavalla|43.79495|11.19657|
141309|Roma Biblioteca Comunale|43.75161|11.18690|
141310|Roma Cioppi|43.75196|11.18739|
141312|San Bartolo Manzoni|43.75307|11.18540|
141318|Marconi Impianti Sportivi|43.75442|11.19300|
143881|Dei Bosconi Monte Fanna|43.81017|11.31477|
144840|Ferrucci Baccano|43.80805|11.31023|
144919|Ferrucci Bosconi|43.80923|11.31359|
144944|Dei Bosconi il Poggiolino|43.81902|11.31940|
144946|Dei Bosconi Villa Ronconi|43.81528|11.31708|
146072|Geminiani Poste|43.79821|11.20740|
146075|Il Pino|43.72969|11.24822|
146076|P. le Vigne|43.73633|11.24545|
146077|P. San Valentino|43.73366|11.24887|
146078|Mulino Nuovo|43.73827|11.24434|
146079|Firenze Autostazione|43.77579|11.24643|SMN
146105|Maragliano Bellini|43.78608|11.23605|
146106|Baracca Paganini|43.78934|11.22389|
146107|Baracchini|43.79444|11.21658|
146108|Pistoiese Baracca|43.79570|11.20332|
146109|Pistoiese Bivio|43.79573|11.20280|
146110|Pratese San Piero a Quaracchi|43.80342|11.18599|
146111|Pratese Sede At|43.80136|11.19020|
146112|Maragliano San Iacopino|43.78430|11.23979|
146113|Baracca Pistoiese|43.79629|11.20348|
146114|Baracca Miccinesi|43.79096|11.22027|
146115|Baracca Leoncavallo|43.78922|11.22379|
146116|Pistoiese San Biagio|43.79445|11.19227|
146121|Pistoiese Sardegna|43.79437|11.19277|
146122|Baracca Pietri|43.79508|11.20732|
146123|Pratese Ferrarin|43.79950|11.19328|
146124|Redi San Donato|43.78851|11.22882|
146138|Mura Etrusche Dupré|43.80900|11.29309|
146139|Costa Case Popolari|43.80893|11.29497|
146140|Costa I Ceanzi|43.80971|11.29894|
146141|Venticinque Aprile del Paretaio|43.81218|11.30160|
146142|Venticinque Aprile Fossato|43.81416|11.30210|
146143|Venticinque Aprile Palagio dei Pesci|43.81710|11.30025|
146144|Venticinque Aprile la Torre|43.81793|11.29845|
146145|Pian di Mugnone FS|43.81735|11.29531|
146150|Pratese Magrini|43.79877|11.19558|
146151|Pratese Palagio degli Spini|43.79972|11.19330|
146152|Pratese Ponte a Giogoli|43.80340|11.18639|
146153|Pratese Primo Settembre|43.79870|11.19572|
146154|Pistoiese Resistenza|43.79409|11.18876|
146155|Maragliano Redi|43.78863|11.23058|
146156|Gori Geminiani|43.79756|11.20517|
146157|Santoni T2 Guidoni|43.79924|11.20784|
146159|Ghirlandaio Matteotti|43.80714|11.29714|
146160|Ferrucci Primo Settembre|43.80826|11.30476|
146161|Ferrucci Peramonda|43.80789|11.30799|
146162|Ferrucci la Querce|43.80817|11.31044|
146163|Ferrucci di Vincigliata|43.80939|11.31379|
146164|Dei Bosconi San Clemente|43.81027|11.31490|
146165|Dei Bosconi San Michele a Muscoli|43.81546|11.31702|
146166|Dei Bosconi Poggiolino|43.81857|11.31918|
146174|Ferrucci Campeggio Fiesole|43.80795|11.30752|
146175|Ferrucci Villa Rinuccino|43.80828|11.30396|
146176|Ferrucci Fossataccio|43.80757|11.30218|
146177|Ferrucci Borgunto|43.80705|11.29675|
146178|Gramsci Piazza Garibaldi|43.80699|11.29448|
146179|Di Vincigliata Villa Peyron|43.80775|11.32397|
146194|Garibaldi Gramsci|43.80688|11.29491|
146195|Matteotti Colzi|43.80736|11.30159|
146210|Di Fontalla della Polveriera|43.81750|11.29546|
146211|Venticinque Aprile la Cipressa|43.81782|11.29870|
146212|Venticinque Aprile Bargellino|43.81679|11.30042|
146213|Venticinque Aprile le Bastiere|43.81403|11.30238|
146214|Venticinque Aprile Villa Vivai|43.81203|11.30177|
146215|Costa Riorbico|43.81009|11.29915|
146216|Costa Sant'anna|43.80895|11.29541|
146217|Mura Etrusche Sant'anna|43.80911|11.29310|
146218|Panzani Unità|43.77432|11.25075|
146219|Dalla Costa|43.75932|11.28379|
146220|Larione|43.75663|11.27986|
146221|Fortini Vinta|43.75317|11.28039|
146222|Fortini Paradiso|43.75053|11.28406|
146223|Fortini I Moccoli|43.74891|11.28443|
146224|Cinque Vie Vinta|43.74706|11.28326|
146225|Cinque Vie Caduti Pian D'ema|43.74573|11.27984|
146226|Cinque Vie Colline|43.74285|11.27431|
146227|Cinque Vie Centro Terapia|43.74200|11.27089|
146228|Cinque Vie Pian dei Giullari|43.74115|11.26715|
146229|Cinque Vie San Michele|43.73942|11.26045|
146230|Galluzzo Via Pietriboni|43.73637|11.22689|
146231|Cinque Vie Monteripaldi|43.73541|11.25728|
146232|Cinque Vie Tozzoli|43.73689|11.25851|
146233|Cinque Vie Scuole|43.73855|11.25968|
146234|Cinque Vie Catinai|43.73936|11.26101|
146235|Cinque Vie A1|43.74113|11.26727|
146236|Cinque Vie Torrente Ema|43.74212|11.27148|
146237|Cinque Vie Pian D'ema|43.74281|11.27435|
146238|Le Cinque Vie|43.74569|11.27987|
146239|Fortini Sant'anna|43.75322|11.28046|
146240|Fortini Larione|43.75584|11.27882|
146241|Fortini Villa Rusciano|43.75914|11.27787|
146242|Foscolo Pindemonte|43.76141|11.23782|
146243|Marignolle Sant'ilario|43.75867|11.23287|
146244|Marignolle Piana|43.75919|11.22914|
146245|Marignolle I Merli|43.75701|11.22648|
146246|Marignolle del Ferrone|43.75606|11.22316|
146247|Marignolle della Pescaia|43.75220|11.21740|
146248|Marignolle|43.74991|11.21664|
146249|Marignolle San Quirichino|43.75218|11.21753|
146250|Marignolle Villa Medicea|43.75406|11.21915|
146251|Marignolle Morelli|43.75602|11.22322|
146252|Marignolle Chiesina|43.75698|11.22659|
146253|Marignolle delle Campora|43.75915|11.22917|
146254|Marignolle Foscolo|43.75858|11.23289|
146255|Foscolo Porta Romana|43.76149|11.23790|
146256|San Giusto della Calza|43.76101|11.24179|PRO
146257|Morelli I Visibelli|43.75690|11.21991|
146258|Morelli Marignolle|43.75436|11.21903|
146259|Delle Bagnese Ponte All'asse|43.74331|11.21389|
146260|Cavatori Cinque Vie|43.73814|11.25902|
146262|Piazza Bacci|43.74043|11.29809|
146263|Ferrero|43.73994|11.29711|
146275|Delle Bagnese Spadini|43.75613|11.19948|
146276|Delle Bagnese Andreotti|43.75300|11.20215|
146277|Delle Bagnese di Scandicci|43.75641|11.19923|
146278|Delle Bagnese Borrani|43.75312|11.20169|
146283|Bagno a Ripoli Robinson|43.75304|11.31760|
146284|Ritortoli Casanuova|43.74651|11.31281|
146285|Ritortoli Baroncelli|43.74662|11.31285|
146311|Arti Don Perosi|43.75478|11.32332|
146319|Peruzzi Romanelli|43.72733|11.32376|
146325|Brigate Partigiane Togliatti|43.72619|11.32094|
146326|Peruzzi Bixio|43.72723|11.32365|
146334|Arti Granacci|43.75413|11.32137|
146335|Arti del Padule|43.75471|11.32339|
146394|Imperiale San Felice|43.75045|11.24702|
146395|Giramontino Torre del Gallo|43.75744|11.25987|
146396|Torre del Gallo Giramontino|43.75631|11.25987|
146397|Torre del Gallo Volsanminiato|43.75458|11.25907|
146398|Torre del Gallo Arcetri|43.75139|11.25623|
146399|Pian dei Giullari Arcetri|43.74898|11.25772|
146400|Fermi|43.75028|11.24944|
146401|Imperiale San Leonardo|43.75066|11.24700|
146402|Pian dei Giullari|43.74733|11.25791|
146403|Pian dei Giullari Torre del Gallo|43.74903|11.25788|
146404|Torre del Gallo Pian dei Giullari|43.75158|11.25632|
146405|Torre del Gallo Unganelli|43.75437|11.25903|
146406|Torre del Gallo Giramonte|43.75614|11.25983|
146407|Giramontino Galilei|43.75751|11.26006|
146460|P. le Vigne|43.73636|11.24560|
146461|Mulino Nuovo|43.73801|11.24467|
146462|P. San Valentino|43.73379|11.24867|
146479|Il Pino|43.73006|11.24841|
148001|Milton|43.78582|11.26140|LIB
148013|Dalla Chiesa Campeggio|43.76627|11.31628|
148079|Talenti|43.77362|11.21547|
148191|Libertà Pier Capponi|43.78357|11.26293|LIB
148196|Libertà Porta San Gallo|43.78348|11.26249|LIB
148331|Dalla Chiesa Aretina|43.76616|11.31595|
149408|Varlungo|43.76788|11.29802|
149409|Aretina Loretino|43.76920|11.32348|
149410|Sella Campofiore|43.76661|11.27850|
149411|Firenze Hub Montelungo|43.78146|11.24603|FOR
149412|Via Quintino Sella 2|43.76697|11.28333|
149413|Via Arnolfo|43.76692|11.27509|
149414|Via Minghetti|43.76844|11.28795|
149415|Via Aretina|43.76843|11.29223|
149416|Beslan T1 Fortezza|43.78021|11.24961|FOR
149767|Bagno a Ripoli Scuole|43.75305|11.31554|
149769|Bagno a Ripoli|43.75216|11.31949|
149958|Firenze Hub Montelungo|43.78110|11.24629|FOR
149959|Strozzi Fallaci|43.78319|11.25242|
149960|Rovezzano|43.76784|11.30735|
149963|Bellariva|43.76881|11.28652|
149965|Beato Angelico Civ.28|43.76779|11.27661|
149966|Rocca Tedalda|43.76802|11.31128|
149971|Viale Gramsci|43.77163|11.27114|BEC
149974|Varlungo|43.76786|11.29929|
149975|Aretina Loretino|43.76924|11.32342|
149980|Via Danimarca|43.75554|11.29780|
149981|Via Badia a Ripoli|43.75509|11.29948|
149982|Rodolico|43.75397|11.30578|
149992|Via Aretina|43.76850|11.29208|
149993|Piagentina|43.76783|11.27853|
151090|I Bottai|43.72549|11.22490|
151092|I Bottai|43.72550|11.22501|
152167|Firenze Autostazione|43.77596|11.24643|SMN
156668|Pratese Sede At|43.80134|11.19013|
156719|Via Pratese, Fr. 162|43.80260|11.18766|
156839|Via Pratese, 57|43.79863|11.19590|
159860|Via Pratese, 85|43.79929|11.19361|
159872|Peretola|43.79876|11.19573|
159880|Palagio degli Spini|43.79942|11.19379|
159882|Ponte a Giogoli|43.80351|11.18620|
160062|Sorgane|43.75432|11.30647|
160072|Bagno a Ripoli Scuole|43.75321|11.31489|
    """.trimIndent()

    private val RAW_STOPS_4: String = """
160073|Bagno a Ripoli|43.75244|11.31878|
160162|Careggi Viale Morgagni|43.80309|11.24550|
160165|Centro Traumatologico Ortopedico|43.80240|11.24744|
160166|Celso|43.79477|11.24549|
160167|Piazza Giovanni Meyer|43.81285|11.25070|
160169|Viale Pieraccini|43.80520|11.24865|
160170|Viale Pieraccini|43.80544|11.24864|
160171|Ospedale Villa Monna Tessa|43.80733|11.25021|
160172|Ospedale Villa Monna Tessa|43.80723|11.24991|
160174|Viale Pieraccini 1|43.81014|11.25024|
160175|Viale Pieraccini 1|43.80967|11.25037|
160176|Teatro Tenda|43.76661|11.29790|
160177|Viale Strozzi|43.78315|11.25241|
160178|Santo Stefano in Pane|43.79869|11.24179|
160180|Cimitero del Pino|43.75569|11.30509|
160183|Teatro Tenda|43.76640|11.29804|
160403|Grassina 1|43.72739|11.29432|
160404|Ponte a Ema Cimitero|43.73720|11.29734|
160409|Ponte a Niccheri 1|43.73387|11.29699|
160412|Via di Ritortoli|43.74674|11.31344|
160413|Via Badia a Ripoli Pensilina|43.75590|11.29902|
160414|San Marcellino 1|43.75310|11.29760|
160415|Ponte a Ema|43.74083|11.29166|
160735|Firenze Novoli Via Maddalena|43.79519|11.23024|
160746|Stazione Leopolda|43.77759|11.23817|
160757|Porta Romana|43.76055|11.24141|PRO
160768|Porta Romana|43.76097|11.24148|PRO
160779|Galluzzo|43.73597|11.22482|
160790|Piazza Tasso|43.76698|11.24010|
160801|Piazza Tasso|43.76709|11.24029|
160812|Le Due Strade|43.74983|11.23565|
160824|Le Due Strade|43.74963|11.23562|
160836|Galluzzo|43.73853|11.22446|
160838|Galluzzo|43.73827|11.22462|
160842|Via Corridoni|43.79062|11.24362|
160850|Romito Cosseria|43.78473|11.24702|
160852|Le Romite|43.74136|11.22476|
160854|Le Romite|43.74100|11.22446|
160861|Galluzzo Via Volterrana|43.73608|11.22326|
160864|Via Senese|43.75811|11.24095|
160871|Scala Orti Oricellari|43.77618|11.24531|SMN
160875|Istituto Volta-gobetti|43.75552|11.31784|
160883|Cavallotti|43.77299|11.23519|
160892|Grassina 1|43.72730|11.29400|
160895|Via Senese|43.75729|11.24050|
160907|La Lastra|43.80650|11.27477|
160917|Bolognese Poggiolino|43.80178|11.26772|
160922|Bivio Ponte a Niccheri|43.73528|11.29673|
160923|Istituto Volta-gobetti|43.75527|11.31791|
160924|Ponte a Ema Distributore|43.73818|11.29233|
160929|Bolognese Trieste|43.79248|11.26139|
160941|Ponte Rosso|43.78728|11.26258|
160948|Pascoli Mafalda di Savoia|43.78632|11.26540|
160960|La Pietra|43.79834|11.26291|
160971|Bolognese 6|43.81670|11.28037|
160981|Bolognese 5|43.81000|11.28119|
161005|Via Forlanini Centro Universitario|43.79339|11.23227|
161016|Firenze Autostazione|43.77583|11.24652|SMN
161028|Filarete Scuole|43.76576|11.21388|
161040|Capolinea Guido da Siena|43.76618|11.21519|
161051|Legnaia|43.76587|11.21180|
161072|Piazza Dalmazia|43.79456|11.23998|
161083|Il Cionfo|43.80373|11.26974|
161094|Via Reginaldo Giuliani|43.79928|11.23899|
161106|Viale Redi|43.78573|11.24118|
161197|Pintuccio|43.76418|11.20910|
161208|Pintuccio|43.76413|11.20926|
161220|Ospedale Torre Galli|43.75864|11.20239|
161244|De Vanni|43.77424|11.23224|
161301|Campo Marte FS|43.77755|11.27610|
161313|Lorenzo il Magnifico|43.78287|11.25375|
161324|Stazione Leopolda|43.77806|11.23856|
161336|Stazione Rifredi|43.80137|11.23777|
161349|Via Reginaldo Giuliani 2|43.80459|11.23401|
161351|Faentina Scuole|43.79406|11.27209|
161352|Poggio Secco Impruneta|43.73190|11.20712|
161353|Faentina 1|43.79712|11.27386|
161354|Via Carlo del Prete 1|43.79427|11.23376|
161356|Leopolda T1 Porta al Prato|43.77712|11.23871|
161358|Piazza Puccini|43.78605|11.22825|
161359|Viale Sestese 1|43.81427|11.22793|
161360|Ferrucci R|43.76291|11.27224|
161361|Via Pisana|43.77230|11.23008|
161362|Via Dell'olivuzzo|43.76864|11.22012|
161363|Via Starnina|43.76859|11.21810|
161364|Viale Michelangiolo|43.75878|11.26936|
161365|Fratelli Rosselli|43.77921|11.24409|
161366|Firenze L.no del Pignone|43.77457|11.23300|
161367|Itc Peano|43.77286|11.29312|
161370|Itc Peano|43.77300|11.29309|
161372|Viale Sestese 2|43.81655|11.22485|
161373|Paisiello|43.78584|11.22539|
161374|Don Minzoni|43.78596|11.26726|
161375|Via del Pollaiolo|43.77222|11.22140|
161376|Piazza Batoni|43.77446|11.22259|
161377|Viale Michelangiolo|43.75861|11.26899|
161378|Firenze Via Gen. Dalla Chiesa|43.76505|11.30924|
161379|San Marcellino 1|43.75336|11.29763|
161381|T1 Sansovino|43.77443|11.22444|
161382|San Bartolo a Cintoia|43.77400|11.19842|
161383|San Bartolo a Cintoia|43.77396|11.19821|
161384|Scandicci Don Gnocchi|43.76074|11.20561|
161385|Giovanni dei Marignolli|43.79160|11.23693|
161387|Viale Galileo|43.75778|11.26032|
161388|Via Firenzuola|43.78694|11.27000|
161389|Via Borghini|43.78727|11.26893|
161390|Ponte alla Badia|43.80439|11.27886|
161392|Ponte alla Badia|43.80428|11.27899|
161393|Don Minzoni|43.78614|11.26739|
161394|Ponte alle Riffe|43.78918|11.27113|
161395|Faentina 1|43.79722|11.27382|
161396|Firenze Hub Montelungo|43.78076|11.24649|FOR
161397|Ponte a Ema Shell|43.74276|11.28831|
161398|Ferrucci a|43.76295|11.27199|
161399|Vincenzo Cuoco|43.79377|11.27292|
161400|Via delle Porte Nuove|43.78191|11.23750|
161401|Via delle Porte Nuove 1|43.77941|11.24047|
161403|Faentina 2|43.79057|11.26853|
161404|Via Toselli|43.78542|11.23132|
161405|Firenze Via Gen. Dalla Chiesa|43.76499|11.30898|
161406|Viale Etruria|43.77251|11.20038|
161408|Il Sodo|43.81059|11.23198|
161409|Via Francavilla|43.77428|11.22405|
161410|Viale Etruria|43.77275|11.20153|
161412|Via Bronzino|43.77338|11.23118|
161413|Viale Talenti|43.77335|11.21636|
161417|Via Carlo del Prete 3|43.79721|11.22748|
161429|Carlo del Prete|43.79637|11.23019|
161441|Lorenzo il Magnifico|43.78466|11.26049|LIB
161444|Pian del Mugnone Polveriera|43.81648|11.29286|
161445|Pian del Mugnone Polveriera|43.81652|11.29275|
161463|Terminal Vittorio Veneto|43.77649|11.23740|
161474|Pian di Mugnone 1|43.82245|11.29795|
161475|Pian del Mugnone Centro|43.81960|11.29504|
161476|Pian del Mugnone Centro|43.81959|11.29486|
161477|Pian di Mugnone Sant'anna|43.81551|11.29071|
161478|Pian di Mugnone Sant'anna|43.81553|11.29055|
161479|Pian di Mugnone 3|43.80880|11.28334|
161480|Pian di Mugnone 3|43.80879|11.28323|
161486|Firenze P.prato Lato P.v.|43.77757|11.23956|
161711|Poggio Secco Impruneta|43.73195|11.20731|
161943|Giogoli Torricella|43.72699|11.20111|
161976|Scandicci Santa Maria|43.75176|11.18711|
162003|I Bottai|43.72549|11.22501|
162036|I Bottai|43.72539|11.22493|
162047|Firenze Bottai|43.72678|11.22459|
162059|Firenze Bottai|43.72671|11.22448|
162155|Antella|43.72727|11.32209|
162159|Ospedale Annunziata|43.73248|11.30521|
162160|I Bassi|43.73326|11.29902|
162363|Il Sodo|43.81041|11.23286|
162364|Via Carlo del Prete 1|43.79422|11.23421|
162365|Piazza Mattei|43.80261|11.23044|
162366|Firenze Nuovo Pignone|43.80627|11.22630|
162367|Piazza Mattei|43.80254|11.23011|
162368|Via Carlo del Prete 3|43.79706|11.22734|
162369|Giorgini|43.79243|11.25153|
162370|La Lastra|43.80647|11.27444|
162373|Bolognese Poggiolino|43.80183|11.26765|
162374|Bolognese Trieste|43.79230|11.26125|
162375|Il Pellegrino|43.78684|11.26237|
162376|Bolognese la Pietra|43.79893|11.26368|
162378|Bolognese 5|43.80879|11.27890|
162380|Bolognese 6|43.81638|11.28004|
162382|Via Trento|43.78893|11.26054|
162383|Via Mariti|43.79300|11.23621|
162385|Firenze Nuovo Pignone|43.80599|11.22570|
162386|Fabroni|43.78995|11.25267|
162387|Il Cionfo|43.80380|11.26954|
162390|Baracca Vecchi|43.79359|11.21137|
162391|Guidoni Crf|43.79774|11.22114|
162393|Via Barsanti|43.79969|11.22918|
162394|Xi Agosto Scuola Carabinieri|43.80622|11.21762|
162395|Nuova Scuola Carabinieri|43.80577|11.21640|
162397|Statuto|43.78647|11.25055|
162398|Ponte Rosso|43.78497|11.26205|LIB
162399|Le Panche|43.80536|11.24108|
162400|Via Baracca 1|43.78971|11.22354|
162401|Via Baracca 2|43.79095|11.22016|
162404|Via Baracca 3|43.79284|11.21393|
162407|Via Reginaldo Giuliani 2|43.80461|11.23413|
162409|Viale Sestese 1|43.81446|11.22789|
162410|Viale Sestese 2|43.81607|11.22570|
162411|Stazione Rifredi|43.80203|11.23734|
162412|Via Mariti|43.79074|11.23411|
162413|Via Reginaldo Giuliani|43.79921|11.23910|
162414|Autolinee Toscane|43.74210|11.28786|
162415|Via Barsanti|43.79977|11.22888|
162416|Carlo del Prete 2|43.79622|11.23010|
162417|Barsanti Guidoni|43.79716|11.22575|
162418|Via Baracca 1|43.78968|11.22339|
162420|Via Ponte alle Mosse 1|43.77940|11.23821|
162421|Via Ponte alle Mosse|43.78543|11.22917|
162423|Via Ponte alle Mosse 2|43.78239|11.23478|
162425|Barsanti Guidoni|43.79722|11.22573|
162431|Pian di Mugnone 1|43.82243|11.29805|
162536|Via di Ritortoli|43.74676|11.31326|
162577|Castello FS|43.82276|11.21920|
162578|Gramsci Leoncavallo|43.82452|11.21672|
162738|Colline|43.73245|11.20172|
162749|Colline|43.73228|11.20099|
162760|Giogolino|43.73323|11.19463|
162771|Giogolino|43.73344|11.19434|
162782|Casa di Riposo Broncigliano|43.74033|11.18702|
162783|Casa di Riposo Broncigliano|43.74010|11.18740|
162800|Scandicci Santa Maria|43.75176|11.18730|
162810|Matteotti Alighieri|43.75353|11.19032|
162821|Matteotti Alighieri|43.75362|11.19038|
162854|Giogoli Melarancio|43.72693|11.20087|
162875|Poccianti Ballerini|43.75629|11.19742|
162906|Poccianti Ballerini|43.75606|11.19654|
162917|Di Scandicci Amendola|43.75861|11.20128|
163012|Antella|43.72706|11.32041|
163072|Castello FS|43.82272|11.21903|
163074|Gramsci Leoncavallo|43.82441|11.21659|
163075|Ospedale Annunziata|43.73229|11.30578|
163084|I Bassi|43.73322|11.29898|
163101|Ponte a Ema Cimitero|43.73754|11.29734|
163348|Via del Romito 1|43.78515|11.24681|
165151|Viale Redi|43.78566|11.24131|
165160|Forlanini Rastrelli|43.79144|11.23064|
165163|Pancaldo-firenze Nova|43.80163|11.23123|
165165|Firenze Via Magellano Civ. 11|43.79907|11.23274|
165166|Magellano Panciatichi|43.80039|11.23275|
165167|Novoli - Regione Toscana|43.79266|11.22253|
165168|Barsanti Guidoni|43.79707|11.22598|
169740|Stazione Leopolda|43.77769|11.23849|
169751|Orti Oricellari|43.77624|11.24539|SMN
169760|Via De' Vanni|43.77425|11.23222|
169768|Le Romite|43.74155|11.22488|
169774|Le Romite|43.74144|11.22463|
169795|P.za Vittorio Veneto|43.77717|11.23865|
169806|Firenze Autostazione|43.77595|11.24636|SMN
169813|Piazza Enrico Mattei|43.80254|11.23001|
169814|Guidoni Valdera|43.79727|11.22128|
169815|Magellano Panciatichi|43.80014|11.23317|
169816|Firenze Piazza Tasso|43.76702|11.24002|
169817|Firenze Via Senese N.52/r|43.75789|11.24075|
169818|Galluzzo|43.73604|11.22312|
169819|Galluzzo|43.73595|11.22477|
169820|Firenze Via Senese N.25/a|43.75809|11.24094|
169821|Firenze Galluzzo|43.73851|11.22465|
169822|Due Strade|43.74949|11.23552|
169823|Porta Romana|43.76137|11.24142|PRO
169824|Piazza Tasso|43.76713|11.24029|
169825|Via Cavallotti|43.77281|11.23509|
169826|Porta Romana|43.76087|11.24131|PRO
169827|Firenze Due Strade|43.74955|11.23530|
169828|Firenze Galluzzo|43.73837|11.22447|
169848|Firenze Bottai|43.72677|11.22459|
169849|Firenze Bottai|43.72671|11.22448|
172795|Stazione T1|43.77602|11.24678|SMN
172940|Stazione Abside SMN|43.77528|11.24868|SMN
172953|T2 Belfiore|43.78193|11.24273|
172954|Redi T2 Buonsignori|43.78778|11.23536|
172955|San Iacopino|43.78422|11.24080|
172956|Argin Grosso Indiano|43.78427|11.19136|
173137|Fra' Bartolommeo Masaccio|43.78415|11.26643|
173138|Proconsolo Corso|43.77141|11.25793|
173191|Ojetti|43.78428|11.29409|
173835|Capolinea Provvisorio Settignano|43.78273|11.32066|
174744|Mille|43.78423|11.27252|
174827|Mannelli Giambologna|43.77999|11.27376|
174828|Campo Marte FS|43.77730|11.27621|
174837|Settignano.|43.78276|11.32067|
175206|Piazza Isidoro del Lungo|43.78043|11.26511|
175207|Piazza Piave|43.76646|11.26823|
175211|Temporanea Piazza Piave.|43.76641|11.26825|
175214|Antella.-|43.72675|11.32064|
175219|Antella.|43.72686|11.32071|
175238|Antella..|43.72671|11.32073|
175257|Villamagna|43.76353|11.28426|
175258|Ferrucci di Rusciano|43.76394|11.27862|
175268|Provvisoria Segni|43.77510|11.27157|
175269|Fermata Segni|43.77514|11.27141|
175270|Fermata Segni 1|43.77501|11.27156|
    """.trimIndent()

    private val RAW_STOP_CHUNKS: List<String> = listOf(RAW_STOPS_0, RAW_STOPS_1, RAW_STOPS_2, RAW_STOPS_3, RAW_STOPS_4)
}
