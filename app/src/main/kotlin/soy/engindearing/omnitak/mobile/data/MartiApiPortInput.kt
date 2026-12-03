package soy.engindearing.omnitak.mobile.data

/**
 * What the optional "Marti API port" field of the Add Server form holds (#199).
 *
 * The Marti REST API (Mission Sync, Data Sync) is served on 8443 by default, and a
 * server that remaps it needs the port said. The field is optional: an empty field
 * means "the default" and is stored as no port at all ([TAKServer.secureApiPort] is
 * null), the way iOS stores it.
 *
 * A typed value is a port only from 1 to 65535. Anything else is [Invalid]: the form
 * says so and does not save, so a port that cannot be dialed never reaches the REST
 * client.
 */
sealed interface MartiApiPortInput {

    /** Left empty: the server keeps the conventional port ([TakRestApiClient.SECURE_API_PORT]). */
    object Default : MartiApiPortInput

    /** A port from 1 to 65535. */
    data class Port(val value: Int) : MartiApiPortInput

    /** Something is typed, and it is not a port from 1 to 65535. */
    object Invalid : MartiApiPortInput

    companion object {
        /** Read the text of the field. Blank (including spaces only) is [Default]. */
        fun parse(text: String): MartiApiPortInput {
            val typed = text.trim()
            if (typed.isEmpty()) return Default
            val number = typed.toIntOrNull() ?: return Invalid
            return if (number in 1..65535) Port(number) else Invalid
        }
    }
}
