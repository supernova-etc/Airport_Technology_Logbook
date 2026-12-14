package com.atlogbook.app.util

object TechnicianFormatter {

    /**
     * Combines selected default technician chips and optional free-text technician names
     * into a comma-separated list with "&" before the last name.
     * Example: ["Arsadi", "Hamid", "Samsul", "Caesar"] -> "Arsadi, Hamid, Samsul & Caesar"
     */
    fun format(selectedTechnicians: List<String>, otherTechniciansInput: String): String {
        val extras = otherTechniciansInput
            .split(",", ";", "&")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val combined = (selectedTechnicians.map { it.trim() }.filter { it.isNotEmpty() } + extras)
            .distinctBy { it.lowercase() }

        return when (combined.size) {
            0 -> ""
            1 -> combined[0]
            2 -> "${combined[0]} & ${combined[1]}"
            else -> "${combined.dropLast(1).joinToString(", ")} & ${combined.last()}"
        }
    }

    /**
     * Parses a formatted technician string back into (selectedDefaults, otherText)
     * for pre-populating the Edit Logbook form.
     */
    fun parse(
        formattedPetugas: String,
        availableDefaults: List<String>
    ): Pair<Set<String>, String> {
        if (formattedPetugas.isBlank() || formattedPetugas.trim() == "-") {
            return emptySet<String>() to ""
        }
        val tokens = formattedPetugas
            .split(",", ";", "&")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val selected = linkedSetOf<String>()
        val others = mutableListOf<String>()

        tokens.forEach { token ->
            val matchedDefault = availableDefaults.firstOrNull { it.equals(token, ignoreCase = true) }
            if (matchedDefault != null) {
                selected.add(matchedDefault)
            } else {
                others.add(token)
            }
        }
        return selected to others.joinToString(", ")
    }
}
