package com.example.data.repository

import com.example.data.local.LocalComplaintEntity
import com.example.data.local.LocalShiftEntity
import com.example.data.local.LocalVehicleLogEntity
import com.google.firebase.firestore.FieldValue
import org.json.JSONArray
import org.json.JSONObject

object SyncPayloadSerializer {

    fun encodeShiftCreate(s: LocalShiftEntity): String {
        val json = JSONObject().apply {
            put("userId", s.userId)
            put("employeeCode", s.employeeCode)
            put("employeeName", s.employeeName)
            if (s.supervisorId.isNotBlank()) put("supervisorId", s.supervisorId)
            if (s.scheduleId.isNotBlank()) put("scheduleId", s.scheduleId)
            put("clientName", s.clientName)
            put("propertyLocation", s.propertyLocation)
            put("unitNumber", s.unitNumber)
            put("dutyDate", s.dutyDate)
            put("startTimeMillis", s.startTimeMillis)
            s.endTimeMillis?.let { put("endTimeMillis", it) }
            put("breakMinutes", s.breakMinutes)
            put("totalMinutes", s.totalMinutes)
            put("overtimeMinutes", s.overtimeMinutes)
            put("overtimeApproved", s.overtimeApproved)
            put("status", s.status)
            put("startLat", s.startLat)
            put("startLng", s.startLng)
            put("startAccuracy", s.startAccuracy)
            s.endLat?.let { put("endLat", it) }
            s.endLng?.let { put("endLng", it) }
            s.endAccuracy?.let { put("endAccuracy", it) }
            put("deviceId", s.deviceId)
            put("createdOnline", s.createdOnline)
            put("locationWarning", s.locationWarning)
            if (s.correctionReason.isNotBlank()) put("correctionReason", s.correctionReason)
            if (s.correctedBy.isNotBlank()) put("correctedBy", s.correctedBy)
            put("transactionId", s.transactionId)
        }
        return json.toString()
    }

    fun encodeShiftEndUpdate(s: LocalShiftEntity): String {
        val json = JSONObject().apply {
            put("endTimeMillis", s.endTimeMillis ?: System.currentTimeMillis())
            put("totalMinutes", s.totalMinutes)
            put("overtimeMinutes", s.overtimeMinutes)
            put("status", s.status)
            put("endLat", s.endLat ?: 0.0)
            put("endLng", s.endLng ?: 0.0)
            put("endAccuracy", s.endAccuracy ?: 0.0)
            put("locationWarning", s.locationWarning)
        }
        return json.toString()
    }

    fun encodeComplaintCreate(c: LocalComplaintEntity): String {
        val photos = try {
            JSONArray(c.photosJson)
        } catch (_: Exception) {
            JSONArray()
        }
        val json = JSONObject().apply {
            put("userId", c.userId)
            put("employeeCode", c.employeeCode)
            put("employeeName", c.employeeName)
            if (c.supervisorId.isNotBlank()) put("supervisorId", c.supervisorId)
            put("clientName", c.clientName)
            put("propertyLocation", c.propertyLocation)
            put("unitNumber", c.unitNumber)
            put("category", c.category)
            put("description", c.description)
            put("photoUrls", photos)
            put("reportedAtMillis", c.reportedAtMillis)
            c.gpsLat?.let { put("gpsLat", it) }
            c.gpsLng?.let { put("gpsLng", it) }
            put("status", c.status)
            if (c.assignedSupervisorName.isNotBlank()) put("assignedSupervisorName", c.assignedSupervisorName)
            put("createdOnline", c.createdOnline)
            put("transactionId", c.transactionId)
        }
        return json.toString()
    }

    fun encodeVehicleStart(v: LocalVehicleLogEntity): String {
        val json = JSONObject().apply {
            put("userId", v.userId)
            put("employeeCode", v.employeeCode)
            put("driverName", v.driverName)
            put("vehicleReg", v.vehicleReg)
            put("vehicleDetails", v.vehicleDetails)
            put("dutyDate", v.dutyDate)
            put("startKm", v.startKm)
            v.endKm?.let { put("endKm", it) }
            put("totalKm", v.totalKm)
            put("fuelExpenseAed", v.fuelExpenseAed)
            put("odometerWarning", v.odometerWarning)
            put("overrideApproved", v.overrideApproved)
            if (v.damageNotes.isNotBlank()) put("damageNotes", v.damageNotes)
            if (v.maintenanceNotes.isNotBlank()) put("maintenanceNotes", v.maintenanceNotes)
            v.startLat?.let { put("startLat", it) }
            v.startLng?.let { put("startLng", it) }
            put("status", v.status)
            put("createdOnline", v.createdOnline)
            put("transactionId", v.transactionId)
        }
        return json.toString()
    }

    fun encodeVehicleEndUpdate(v: LocalVehicleLogEntity): String {
        val json = JSONObject().apply {
            put("endKm", v.endKm ?: v.startKm)
            put("totalKm", v.totalKm)
            put("fuelExpenseAed", v.fuelExpenseAed)
            put("odometerWarning", v.odometerWarning)
            put("damageNotes", v.damageNotes)
            put("maintenanceNotes", v.maintenanceNotes)
            v.endLat?.let { put("endLat", it) }
            v.endLng?.let { put("endLng", it) }
            put("status", v.status)
        }
        return json.toString()
    }

    fun decodeToFirestoreMap(payloadJson: String, isCreate: Boolean): Map<String, Any> {
        val json = JSONObject(payloadJson)
        val map = mutableMapOf<String, Any>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = json.get(key)
            when (value) {
                JSONObject.NULL -> Unit
                is JSONArray -> {
                    val list = mutableListOf<String>()
                    for (i in 0 until value.length()) {
                        list.add(value.optString(i))
                    }
                    map[key] = list
                }
                is Int -> map[key] = value.toLong()
                else -> map[key] = value
            }
        }
        if (isCreate) {
            map["createdAt"] = FieldValue.serverTimestamp()
        }
        map["updatedAt"] = FieldValue.serverTimestamp()
        return map
    }

    fun decodeStringList(photosJson: String): List<String> {
        return try {
            val arr = JSONArray(photosJson)
            List(arr.length()) { idx -> arr.optString(idx) }.filter { it.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun encodeStringList(list: List<String>): String = JSONArray(list).toString()
}
