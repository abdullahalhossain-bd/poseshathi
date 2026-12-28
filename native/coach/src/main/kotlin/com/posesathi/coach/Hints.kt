package com.posesathi.coach

/** Bengali hint strings. To be reviewed by the designer. */
object Hints {
    const val GENERIC = "পোজটা আরেকটু মিলিয়ে নিন"
    const val MORE_LIGHT = "আলোর দিকে মুখ ঘোরান"
    const val BACKLIGHT = "পেছনে আলো বেশি, একটু ঘুরে দাঁড়ান"
    const val LEVEL_PHONE = "ফোনটা সোজা করে ধরুন"
    const val COME_CLOSER = "একটু কাছে আসুন"
    const val STEP_BACK = "একটু পিছিয়ে যান"
    const val MOVE_LEFT = "একটু বামে সরে দাঁড়ান"
    const val MOVE_RIGHT = "একটু ডানে সরে দাঁড়ান"
    const val HEAD_MERGE = "মাথার ঠিক পেছনে কিছু একটা আছে, একটু ডানে বা বামে সরে দাঁড়ান"
    const val BUSY_BACKGROUND = "পেছনের জায়গাটা একটু বেশি ব্যস্ত, কাছে ফাঁকা দেয়াল বা খোলা জায়গা খুঁজুন"

    private val joints = mapOf(
        "left_upper_arm" to "বাঁ হাতের উপরের অংশ",
        "right_upper_arm" to "ডান হাতের উপরের অংশ",
        "left_forearm" to "বাঁ হাতের কনুই থেকে নিচের অংশ",
        "right_forearm" to "ডান হাতের কনুই থেকে নিচের অংশ",
        "left_thigh" to "বাঁ ঊরু",
        "right_thigh" to "ডান ঊরু",
        "left_shin" to "বাঁ পায়ের নিচের অংশ",
        "right_shin" to "ডান পায়ের নিচের অংশ",
    )

    fun forJoint(joint: String?): String = joints[joint]?.let { "$it আউটলাইনের সাথে মেলান" } ?: GENERIC
}
