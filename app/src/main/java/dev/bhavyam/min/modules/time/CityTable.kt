package dev.bhavyam.min.modules.time

import java.time.ZoneId

/** A place the clock can be read in: [name] as it is shown, and its [zone]. */
internal class Place(val name: String, val zone: ZoneId)

/**
 * The cities people ask the time of, with the names they use for them (a country's name stands for
 * its capital; "nyc", "la", "sf" for the big three). Android has no list of places to search, so
 * this is it: one line per city, `name | zone | other names, …`.
 */
internal object CityTable {

    fun find(name: String): Place? = byName[name]

    private val byName: Map<String, Place> by lazy {
        val found = HashMap<String, Place>(512)
        for (line in LINES.lineSequence()) {
            val (name, zone, others) = line.split('|').map(String::trim)
            val place = Place(name, ZoneId.of(zone))
            found[name.lowercase()] = place
            if (others.isNotEmpty()) others.split(',').forEach { found[it.trim()] = place }
        }
        found
    }

    private val LINES = """
New York|America/New_York|nyc, new york city, ny
Los Angeles|America/Los_Angeles|la, lax
San Francisco|America/Los_Angeles|sf, san fran
Chicago|America/Chicago|
Houston|America/Chicago|
Dallas|America/Chicago|
Austin|America/Chicago|
Minneapolis|America/Chicago|
New Orleans|America/Chicago|
Denver|America/Denver|
Phoenix|America/Phoenix|
Seattle|America/Los_Angeles|
Portland|America/Los_Angeles|
San Diego|America/Los_Angeles|
Las Vegas|America/Los_Angeles|vegas
Boston|America/New_York|
Washington|America/New_York|dc, washington dc
Philadelphia|America/New_York|philly
Miami|America/New_York|
Atlanta|America/New_York|
Detroit|America/New_York|
Honolulu|Pacific/Honolulu|hawaii
Anchorage|America/Anchorage|alaska
Toronto|America/Toronto|
Montreal|America/Toronto|
Ottawa|America/Toronto|
Vancouver|America/Vancouver|
Calgary|America/Edmonton|edmonton
Winnipeg|America/Winnipeg|
Halifax|America/Halifax|
Mexico City|America/Mexico_City|mexico
Guadalajara|America/Mexico_City|
Havana|America/Havana|cuba
Panama City|America/Panama|panama
San Juan|America/Puerto_Rico|puerto rico
Kingston|America/Jamaica|jamaica
Sao Paulo|America/Sao_Paulo|são paulo, brazil
Rio de Janeiro|America/Sao_Paulo|rio
Buenos Aires|America/Argentina/Buenos_Aires|argentina
Santiago|America/Santiago|chile
Lima|America/Lima|peru
Bogota|America/Bogota|bogotá, colombia
Caracas|America/Caracas|venezuela
Quito|America/Guayaquil|ecuador
Montevideo|America/Montevideo|uruguay
La Paz|America/La_Paz|bolivia
London|Europe/London|uk, england, britain
Edinburgh|Europe/London|scotland
Manchester|Europe/London|
Dublin|Europe/Dublin|ireland
Lisbon|Europe/Lisbon|portugal
Madrid|Europe/Madrid|spain
Barcelona|Europe/Madrid|
Paris|Europe/Paris|france
Brussels|Europe/Brussels|belgium
Amsterdam|Europe/Amsterdam|netherlands, holland
Berlin|Europe/Berlin|germany
Frankfurt|Europe/Berlin|
Munich|Europe/Berlin|
Hamburg|Europe/Berlin|
Zurich|Europe/Zurich|zürich, switzerland, geneva
Vienna|Europe/Vienna|austria
Rome|Europe/Rome|italy
Milan|Europe/Rome|
Prague|Europe/Prague|czechia
Warsaw|Europe/Warsaw|poland
Budapest|Europe/Budapest|hungary
Copenhagen|Europe/Copenhagen|denmark
Stockholm|Europe/Stockholm|sweden
Oslo|Europe/Oslo|norway
Helsinki|Europe/Helsinki|finland
Athens|Europe/Athens|greece
Istanbul|Europe/Istanbul|turkey
Moscow|Europe/Moscow|russia
Saint Petersburg|Europe/Moscow|st petersburg, petersburg
Kyiv|Europe/Kyiv|kiev, ukraine
Bucharest|Europe/Bucharest|romania
Sofia|Europe/Sofia|bulgaria
Belgrade|Europe/Belgrade|serbia
Zagreb|Europe/Zagreb|croatia
Reykjavik|Atlantic/Reykjavik|iceland
Cairo|Africa/Cairo|egypt
Lagos|Africa/Lagos|nigeria
Nairobi|Africa/Nairobi|kenya
Johannesburg|Africa/Johannesburg|joburg, south africa, cape town
Casablanca|Africa/Casablanca|morocco
Algiers|Africa/Algiers|algeria
Tunis|Africa/Tunis|tunisia
Accra|Africa/Accra|ghana
Addis Ababa|Africa/Addis_Ababa|ethiopia
Dar es Salaam|Africa/Dar_es_Salaam|tanzania
Kampala|Africa/Kampala|uganda
Kinshasa|Africa/Kinshasa|congo
Dakar|Africa/Dakar|senegal
Luanda|Africa/Luanda|angola
Harare|Africa/Harare|zimbabwe
Khartoum|Africa/Khartoum|sudan
Dubai|Asia/Dubai|uae, abu dhabi
Riyadh|Asia/Riyadh|saudi arabia, jeddah
Doha|Asia/Qatar|qatar
Kuwait City|Asia/Kuwait|kuwait
Manama|Asia/Bahrain|bahrain
Muscat|Asia/Muscat|oman
Baghdad|Asia/Baghdad|iraq
Tehran|Asia/Tehran|iran
Jerusalem|Asia/Jerusalem|tel aviv, israel
Beirut|Asia/Beirut|lebanon
Amman|Asia/Amman|jordan
Delhi|Asia/Kolkata|new delhi, india
Mumbai|Asia/Kolkata|bombay
Bangalore|Asia/Kolkata|bengaluru
Chennai|Asia/Kolkata|madras
Kolkata|Asia/Kolkata|calcutta
Hyderabad|Asia/Kolkata|
Pune|Asia/Kolkata|
Ahmedabad|Asia/Kolkata|
Karachi|Asia/Karachi|pakistan
Lahore|Asia/Karachi|
Islamabad|Asia/Karachi|
Dhaka|Asia/Dhaka|bangladesh
Kathmandu|Asia/Kathmandu|nepal
Colombo|Asia/Colombo|sri lanka
Kabul|Asia/Kabul|afghanistan
Tashkent|Asia/Tashkent|uzbekistan
Almaty|Asia/Almaty|kazakhstan
Bangkok|Asia/Bangkok|thailand
Hanoi|Asia/Ho_Chi_Minh|vietnam
Ho Chi Minh City|Asia/Ho_Chi_Minh|saigon
Phnom Penh|Asia/Phnom_Penh|cambodia
Yangon|Asia/Yangon|myanmar, rangoon
Jakarta|Asia/Jakarta|indonesia
Kuala Lumpur|Asia/Kuala_Lumpur|kl, malaysia
Singapore|Asia/Singapore|
Manila|Asia/Manila|philippines
Hong Kong|Asia/Hong_Kong|hk
Beijing|Asia/Shanghai|china
Shanghai|Asia/Shanghai|
Shenzhen|Asia/Shanghai|
Guangzhou|Asia/Shanghai|
Taipei|Asia/Taipei|taiwan
Seoul|Asia/Seoul|korea, south korea
Busan|Asia/Seoul|
Tokyo|Asia/Tokyo|japan
Osaka|Asia/Tokyo|
Kyoto|Asia/Tokyo|
Ulaanbaatar|Asia/Ulaanbaatar|mongolia
Sydney|Australia/Sydney|canberra, australia
Melbourne|Australia/Melbourne|
Brisbane|Australia/Brisbane|
Perth|Australia/Perth|
Adelaide|Australia/Adelaide|
Darwin|Australia/Darwin|
Hobart|Australia/Hobart|tasmania
Auckland|Pacific/Auckland|nz, new zealand, wellington
Suva|Pacific/Fiji|fiji
""".trimIndent()
}
