package app.mymusclemap.domain.entitlement

/**
 * Whether new testers may enter the Founding Tester Program.
 *
 * This is release configuration. It is not a user's [FounderProgramStatus], not a Pro grant,
 * and [EntitlementResolver] does not read it. [Closed] stops new enrollment only.
 */
enum class FounderProgramAvailability {
    Open,
    Closed
}

/**
 * Client configuration and the last successful `founderProgramActive` read.
 *
 * A null remote value means the availability read has not succeeded yet, failed, or
 * omitted the field. That is not confirmed closure. A stored false from the last
 * successful read is confirmed closure. [FounderProgramAvailability.Closed] on the
 * client stops new enrollment even when the backend flag is true.
 */
fun effectiveFounderEnrollment(
    client: FounderProgramAvailability,
    remoteActive: Boolean?
): FounderProgramAvailability {
    if (client == FounderProgramAvailability.Closed || remoteActive == false) {
        return FounderProgramAvailability.Closed
    }
    return FounderProgramAvailability.Open
}
