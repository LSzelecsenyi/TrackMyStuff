package app.mymusclemap.ui.membership

import app.mymusclemap.domain.entitlement.EffectiveEntitlement
import app.mymusclemap.domain.entitlement.FounderProgramStatus

/**
 * What the Overview header chip should show.
 *
 * Program labels come from Founder status and, for someone not enrolled, from
 * whether new enrollment is open. [EffectiveEntitlement.founderRecognized] can
 * keep the Founder label when the local program record has not been restored.
 * Generic Pro is a separate chip and is not a Founder status.
 * [MembershipPresentation.companionPro] adds that chip beside a program label
 * that does not already say Pro, when effective access grants Pro.
 * This type does not grant or revoke access.
 */
enum class MembershipBadge {
    None,
    Pro,
    Program
}

enum class MembershipProgramLabel {
    JoinFounder,
    Tester,
    TesterPro,
    Pending,
    Founder,
    ProgramEnded
}

enum class MembershipTone {
    Active,
    Terminal,
    Pro
}

/** Short explanation for unrelated Pro. Founder Program states open the program screen. */
enum class MembershipDetail {
    Pro
}

data class MembershipPresentation(
    val badge: MembershipBadge,
    val label: MembershipProgramLabel? = null,
    val tone: MembershipTone = MembershipTone.Pro,
    val detail: MembershipDetail? = null,
    val companionPro: Boolean = false
) {
    val opensProgram: Boolean
        get() = badge == MembershipBadge.Program

    val explainsPro: Boolean
        get() = badge == MembershipBadge.Pro && detail == MembershipDetail.Pro

    companion object {
        val None = MembershipPresentation(MembershipBadge.None, tone = MembershipTone.Pro, detail = null)
    }
}

fun membershipPresentation(
    entitlement: EffectiveEntitlement,
    founderStatus: FounderProgramStatus,
    enrollmentOpen: Boolean = true
): MembershipPresentation {
    val label = programLabel(
        status = founderStatus,
        founderRecognized = entitlement.founderRecognized,
        enrollmentOpen = enrollmentOpen
    )
    if (label != null) {
        return MembershipPresentation(
            badge = MembershipBadge.Program,
            label = label,
            tone = if (label == MembershipProgramLabel.ProgramEnded) {
                MembershipTone.Terminal
            } else {
                MembershipTone.Active
            },
            companionPro = entitlement.grantsPro && label != MembershipProgramLabel.TesterPro
        )
    }
    if (entitlement.grantsPro) {
        return MembershipPresentation(
            badge = MembershipBadge.Pro,
            tone = MembershipTone.Pro,
            detail = MembershipDetail.Pro
        )
    }
    return MembershipPresentation.None
}

private fun programLabel(
    status: FounderProgramStatus,
    founderRecognized: Boolean,
    enrollmentOpen: Boolean
): MembershipProgramLabel? {
    return when (status) {
        FounderProgramStatus.ActiveFree -> MembershipProgramLabel.Tester
        FounderProgramStatus.ActivePro -> MembershipProgramLabel.TesterPro
        FounderProgramStatus.PendingApproval -> MembershipProgramLabel.Pending
        FounderProgramStatus.Approved -> MembershipProgramLabel.Founder
        FounderProgramStatus.Expired,
        FounderProgramStatus.Rejected -> MembershipProgramLabel.ProgramEnded
        FounderProgramStatus.NotEnrolled -> when {
            founderRecognized -> MembershipProgramLabel.Founder
            enrollmentOpen -> MembershipProgramLabel.JoinFounder
            else -> null
        }
    }
}
