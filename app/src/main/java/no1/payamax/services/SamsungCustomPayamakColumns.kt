@file:Suppress("unused")

package no1.payamax.services

import android.database.Cursor

/**
 * Non-standard columns that Samsung adds to the SMS provider. They are undocumented, may be
 * missing on any device or firmware (index -1), and should never be required for core logic.
 */
class SamsungCustomPayamakColumns(cursor: Cursor) {
    val deletableIndex = cursor.getColumnIndex("deletable")
    val simSlotIndex = cursor.getColumnIndex("sim_slot")
    val simImsiIndex = cursor.getColumnIndex("sim_imsi")
    val hiddenIndex = cursor.getColumnIndex("hidden")
    val groupIdIndex = cursor.getColumnIndex("group_id")
    val groupTypeIndex = cursor.getColumnIndex("group_type")
    val deliveryDateIndex = cursor.getColumnIndex("delivery_date")
    val appIdIndex = cursor.getColumnIndex("app_id")
    val msgIdIndex = cursor.getColumnIndex("msg_id")
    val callbackNumberIndex = cursor.getColumnIndex("callback_number")
    val reservedIndex = cursor.getColumnIndex("reserved")
    val priIndex = cursor.getColumnIndex("pri")
    val teleserviceIdIndex = cursor.getColumnIndex("teleservice_id")
    val linkUrlIndex = cursor.getColumnIndex("link_url")
    val svcCmdIndex = cursor.getColumnIndex("svc_cmd")
    val svcCmdContentIndex = cursor.getColumnIndex("svc_cmd_content")
    val roamPendingIndex = cursor.getColumnIndex("roam_pending")
    val spamReportIndex = cursor.getColumnIndex("spam_report")
    val secretModeIndex = cursor.getColumnIndex("secret_mode")
    val safeMessageIndex = cursor.getColumnIndex("safe_message")
    val favoriteIndex = cursor.getColumnIndex("favorite")
    val dRptCntIndex = cursor.getColumnIndex("d_rpt_cnt")
    val usingModeIndex = cursor.getColumnIndex("using_mode")
    val fromAddressIndex = cursor.getColumnIndex("from_address")
    val announcementsSubtypeIndex = cursor.getColumnIndex("announcements_subtype")
    val announcementsScenarioIdIndex = cursor.getColumnIndex("announcements_scenario_id")
    val deviceNameIndex = cursor.getColumnIndex("device_name")
    val correlationTagIndex = cursor.getColumnIndex("correlation_tag")
    val objectIdIndex = cursor.getColumnIndex("object_id")
    val cmcPropIndex = cursor.getColumnIndex("cmc_prop")
    val binInfoIndex = cursor.getColumnIndex("bin_info")
    val reOriginalBodyIndex = cursor.getColumnIndex("re_original_body")
    val reBodyIndex = cursor.getColumnIndex("re_body")
    val reOriginalKeyIndex = cursor.getColumnIndex("re_original_key")
    val reRecipientAddressIndex = cursor.getColumnIndex("re_recipient_address")
    val reContentUriIndex = cursor.getColumnIndex("re_content_uri")
    val reContentTypeIndex = cursor.getColumnIndex("re_content_type")
    val reFileNameIndex = cursor.getColumnIndex("re_file_name")
    val reTypeIndex = cursor.getColumnIndex("re_type")
    val reCountInfoIndex = cursor.getColumnIndex("re_count_info")
}
