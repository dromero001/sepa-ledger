package io.github.dromero001.sepaledger.domain.account

/**
 * IBAN length by country for the countries in the geographical scope of the SEPA schemes (EPC409-09), as published
 * in the SWIFT IBAN Registry (ISO 13616). Territories that use their parent country's IBAN (Åland, the French
 * overseas departments, Jersey, Guernsey, the Isle of Man...) are covered by that country's code.
 */
internal val sepaIbanLengths: Map<String, Int> =
    mapOf(
        "AD" to 24, // Andorra
        "AL" to 28, // Albania
        "AT" to 20, // Austria
        "BE" to 16, // Belgium
        "BG" to 22, // Bulgaria
        "CH" to 21, // Switzerland
        "CY" to 28, // Cyprus
        "CZ" to 24, // Czechia
        "DE" to 22, // Germany
        "DK" to 18, // Denmark
        "EE" to 20, // Estonia
        "ES" to 24, // Spain
        "FI" to 18, // Finland
        "FR" to 27, // France
        "GB" to 22, // United Kingdom
        "GI" to 23, // Gibraltar
        "GR" to 27, // Greece
        "HR" to 21, // Croatia
        "HU" to 28, // Hungary
        "IE" to 22, // Ireland
        "IS" to 26, // Iceland
        "IT" to 27, // Italy
        "LI" to 21, // Liechtenstein
        "LT" to 20, // Lithuania
        "LU" to 20, // Luxembourg
        "LV" to 21, // Latvia
        "MC" to 27, // Monaco
        "MD" to 24, // Moldova
        "ME" to 22, // Montenegro
        "MK" to 19, // North Macedonia
        "MT" to 31, // Malta
        "NL" to 18, // Netherlands
        "NO" to 15, // Norway
        "PL" to 28, // Poland
        "PT" to 25, // Portugal
        "RO" to 24, // Romania
        "RS" to 22, // Serbia
        "SE" to 24, // Sweden
        "SI" to 19, // Slovenia
        "SK" to 24, // Slovakia
        "SM" to 27, // San Marino
        "VA" to 22, // Vatican City
    )

/**
 * The countries of the European Economic Area (the EU plus Iceland, Liechtenstein and Norway). A transfer to or from a
 * bank in a SEPA country outside it needs the postal addresses of the parties (EU Regulation 2023/1113).
 */
internal val eeaCountries: Set<String> =
    listOf(
        "AT BE BG CY CZ DE DK EE ES FI FR GR HR HU IE IT LT LU LV MT NL PL PT RO SE SI SK", // the European Union
        "IS LI NO", // the rest of the EEA
    ).flatMap { it.split(" ") }.toSet()
