package com.example.llegadadelbebe

import com.example.llegadadelbebe.core.storage.LocalPreferences
import com.example.llegadadelbebe.core.ui.MaternalTimeBucket
import com.example.llegadadelbebe.core.ui.classifyMedicationTimeBucket
import com.example.llegadadelbebe.core.ui.greetingForHour
import org.junit.Assert.assertEquals
import org.junit.Test

class MaternalUxAuditTest {

    @Test
    fun testGreetingForHour_CoversDayPhases() {
        assertEquals("Buenos días", greetingForHour(5))
        assertEquals("Buenos días", greetingForHour(9))
        assertEquals("Buenos días", greetingForHour(11))
        assertEquals("Buenas tardes", greetingForHour(12))
        assertEquals("Buenas tardes", greetingForHour(15))
        assertEquals("Buenas tardes", greetingForHour(18))
        assertEquals("Buenas noches", greetingForHour(19))
        assertEquals("Buenas noches", greetingForHour(23))
        assertEquals("Buenas noches", greetingForHour(0))
        assertEquals("Buenas noches", greetingForHour(4))
    }

    @Test
    fun testClassifyMedicationTimeBucket_GroupsSchedulesNaturally() {
        assertEquals(MaternalTimeBucket.MORNING, classifyMedicationTimeBucket("08:00"))
        assertEquals(MaternalTimeBucket.MORNING, classifyMedicationTimeBucket("11:30"))
        assertEquals(MaternalTimeBucket.AFTERNOON, classifyMedicationTimeBucket("12:00"))
        assertEquals(MaternalTimeBucket.AFTERNOON, classifyMedicationTimeBucket("14:30"))
        assertEquals(MaternalTimeBucket.NIGHT, classifyMedicationTimeBucket("20:00"))
        assertEquals(MaternalTimeBucket.NIGHT, classifyMedicationTimeBucket("22:15"))
        assertEquals(MaternalTimeBucket.NIGHT, classifyMedicationTimeBucket("01:00"))
    }

    @Test
    fun testDefaultBabyName_IsEthanEduardo() {
        assertEquals("Ethan Eduardo", LocalPreferences.DEFAULT_BABY_NAME)
    }
}
