package com.example.vpn

object CountryUtils {
    private val countryNamesPt = mapOf(
        "BR" to "Brasil",
        "US" to "Estados Unidos",
        "CA" to "Canadá",
        "JP" to "Japão",
        "KR" to "Coreia do Sul",
        "DE" to "Alemanha",
        "FR" to "França",
        "GB" to "Reino Unido",
        "UK" to "Reino Unido",
        "NL" to "Países Baixos",
        "CH" to "Suíça",
        "SE" to "Suécia",
        "NO" to "Noruega",
        "FI" to "Finlândia",
        "ES" to "Espanha",
        "IT" to "Itália",
        "PT" to "Portugal",
        "PL" to "Polônia",
        "AT" to "Áustria",
        "BE" to "Bélgica",
        "CZ" to "República Tcheca",
        "RO" to "Romênia",
        "UA" to "Ucrânia",
        "RU" to "Rússia",
        "SG" to "Singapura",
        "HK" to "Hong Kong",
        "TW" to "Taiwan",
        "TH" to "Tailândia",
        "VN" to "Vietnã",
        "ID" to "Indonésia",
        "MY" to "Malásia",
        "PH" to "Filipinas",
        "IN" to "Índia",
        "AU" to "Austrália",
        "NZ" to "Nova Zelândia",
        "MX" to "México",
        "AR" to "Argentina",
        "CL" to "Chile",
        "CO" to "Colômbia",
        "ZA" to "África do Sul",
        "TR" to "Turquia",
        "IL" to "Israel",
        "CY" to "Chipre",
        "GL" to "Global",
        "EU" to "Europa",
    )

    fun flagEmoji(countryCode: String): String {
        val cc = countryCode.trim().uppercase()
        if (cc == "GL" || cc == "XX" || cc == "CU" || cc.length != 2) return "🌐"
        val normalized = if (cc == "UK") "GB" else cc
        val first = normalized[0]
        val second = normalized[1]
        if (first !in 'A'..'Z' || second !in 'A'..'Z') return "🌐"
        val base = 0x1F1E6
        val c1 = base + (first - 'A')
        val c2 = base + (second - 'A')
        return String(Character.toChars(c1)) + String(Character.toChars(c2))
    }

    fun countryNamePt(countryCode: String, fallback: String = ""): String {
        val cc = countryCode.trim().uppercase()
        return countryNamesPt[cc] ?: fallback.ifBlank { cc }
    }
}
