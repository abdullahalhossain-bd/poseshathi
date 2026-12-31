package com.posesathi.coach

/** Bengali hint strings. To be reviewed by the designer. */
object Hints {
    const val GENERIC = "পোজটা আরেকটু মিলিয়ে নিন"
    // "কাকে কী করতে হবে" বোঝাতে: CAMERA যিনি ছবি তুলছেন, MODEL যিনি পোজ দিচ্ছেন।
    private const val CAMERA = "ক্যামেরাম্যান: "
    private const val MODEL = "পোজদাতা: "

    const val MORE_LIGHT = MODEL + "আলোর দিকে মুখ ঘোরান"
    const val BACKLIGHT = MODEL + "পেছনে আলো বেশি, একটু ঘুরে দাঁড়ান"
    const val LEVEL_PHONE = CAMERA + "ফোনটা সোজা করে ধরুন"
    const val COME_CLOSER = CAMERA + "একটু কাছে যান"
    const val HALF_CLOSER = CAMERA + "কাছে আসুন, কোমর পর্যন্ত রাখুন"
    const val STEP_BACK = CAMERA + "মাথা কাটা যাচ্ছে, একটু পিছিয়ে যান"
    const val FEET_CUT = CAMERA + "পা কাটা যাচ্ছে, একটু পিছিয়ে যান"
    const val HAND_CUT = CAMERA + "হাত ফ্রেমের বাইরে যাচ্ছে, একটু পিছিয়ে যান"
    const val TILT_DOWN = CAMERA + "ওপরে ফাঁকা বেশি, ফোনের মুখ একটু নিচে নামান"
    const val PAN_LEFT = CAMERA + "ফোনটা একটু বামে ঘোরান"
    const val PAN_RIGHT = CAMERA + "ফোনটা একটু ডানে ঘোরান"
    const val BLENDS_IN = MODEL + "জামার রং পেছনের সাথে মিশে যাচ্ছে, অন্য রঙের সামনে যান"
    const val LOWER_TO_WAIST = CAMERA + "ফোনটা কোমরের উচ্চতায় নামিয়ে সোজা ধরুন"
    const val RAISE_TO_WAIST = CAMERA + "ফোনটা কোমরের উচ্চতায় তুলে সোজা ধরুন"
    const val LOWER_TO_CHEST = CAMERA + "ফোনটা বুকের উচ্চতায় নামিয়ে সোজা ধরুন"
    const val RAISE_TO_CHEST = CAMERA + "ফোনটা বুকের উচ্চতায় তুলে সোজা ধরুন"
    const val SELFIE_HIGHER = "ফোনটা চোখের একটু ওপরে তুলুন"
    const val SELFIE_LOWER = "ফোনটা একটু নিচে নামান"
    const val BIKE_CROUCH = CAMERA + "নিচু হয়ে বসুন, ফোন নিচে নামিয়ে সামান্য ওপরে তাক করুন"
    const val BIKE_STEP_BACK = CAMERA + "একটু পেছনে যান, পুরো বাইক ও চাকা ফ্রেমে আনুন"
    const val BIKE_TILT_UP = CAMERA + "ফোনের মুখ আরেকটু ওপরে তাক করুন (লো-অ্যাঙ্গেল)"
    const val CHIN_DOWN = MODEL + "মুখ একটু নিচু করুন"
    const val HEAD_DOWN = MODEL + "মাথাটা আরেকটু নিচু করুন"
    const val HEAD_UP = MODEL + "মাথাটা আরেকটু সোজা/ওপরে তুলুন"
    const val LEFT_HAND_TO_HEAD = MODEL + "বাঁ হাতটা মাথার/মুখের কাছে আনুন"
    const val RIGHT_HAND_TO_HEAD = MODEL + "ডান হাতটা মাথার/মুখের কাছে আনুন"
    const val HEAD_MERGE = MODEL + "মাথার পেছনে কিছু আছে, একপাশে সরে দাঁড়ান"
    const val BUSY_BACKGROUND = MODEL + "পেছনটা ঘিঞ্জি, ফাঁকা দেয়াল বা খোলা জায়গায় যান"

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

    fun forJoint(joint: String?): String = when (joint) {
        "head_down" -> HEAD_DOWN
        "head_up" -> HEAD_UP
        "left_hand_head" -> LEFT_HAND_TO_HEAD
        "right_hand_head" -> RIGHT_HAND_TO_HEAD
        else -> joints[joint]?.let { "$it আউটলাইনের সাথে মেলান" } ?: GENERIC
    }
}
