// CommandSet interface from THATMUCH/Muse_portal, Apache-2.0 (see NOTICE).
package com.portalmuse.core

import org.json.JSONObject

/** A group of commands the device offers to Muse. */
interface CommandSet {
    fun specs(): Map<String, JSONObject>

    /** `null` if [command] does not belong to this group. */
    fun run(command: String, params: JSONObject): JSONObject?
}
