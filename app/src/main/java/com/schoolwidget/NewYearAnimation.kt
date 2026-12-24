package com.schoolwidget

/**
 * High-resolution vector frames for the New Year widget celebration.
 *
 * The artwork is stored as scalable Android vector resources, not bitmaps
 * embedded in RemoteViews. This keeps the image crisp at different widget
 * sizes and avoids sending dozens of large bitmaps through Binder.
 */
object NewYearAnimation {
    const val FRAME_COUNT = 60
    const val FLIP_INTERVAL_MS = 90

    fun frameResources(): IntArray = intArrayOf(
        R.drawable.newyear_frame_00,
        R.drawable.newyear_frame_01,
        R.drawable.newyear_frame_02,
        R.drawable.newyear_frame_03,
        R.drawable.newyear_frame_04,
        R.drawable.newyear_frame_05,
        R.drawable.newyear_frame_06,
        R.drawable.newyear_frame_07,
        R.drawable.newyear_frame_08,
        R.drawable.newyear_frame_09,
        R.drawable.newyear_frame_10,
        R.drawable.newyear_frame_11,
        R.drawable.newyear_frame_12,
        R.drawable.newyear_frame_13,
        R.drawable.newyear_frame_14,
        R.drawable.newyear_frame_15,
        R.drawable.newyear_frame_16,
        R.drawable.newyear_frame_17,
        R.drawable.newyear_frame_18,
        R.drawable.newyear_frame_19,
        R.drawable.newyear_frame_20,
        R.drawable.newyear_frame_21,
        R.drawable.newyear_frame_22,
        R.drawable.newyear_frame_23,
        R.drawable.newyear_frame_24,
        R.drawable.newyear_frame_25,
        R.drawable.newyear_frame_26,
        R.drawable.newyear_frame_27,
        R.drawable.newyear_frame_28,
        R.drawable.newyear_frame_29,
        R.drawable.newyear_frame_30,
        R.drawable.newyear_frame_31,
        R.drawable.newyear_frame_32,
        R.drawable.newyear_frame_33,
        R.drawable.newyear_frame_34,
        R.drawable.newyear_frame_35,
        R.drawable.newyear_frame_36,
        R.drawable.newyear_frame_37,
        R.drawable.newyear_frame_38,
        R.drawable.newyear_frame_39,
        R.drawable.newyear_frame_40,
        R.drawable.newyear_frame_41,
        R.drawable.newyear_frame_42,
        R.drawable.newyear_frame_43,
        R.drawable.newyear_frame_44,
        R.drawable.newyear_frame_45,
        R.drawable.newyear_frame_46,
        R.drawable.newyear_frame_47,
        R.drawable.newyear_frame_48,
        R.drawable.newyear_frame_49,
        R.drawable.newyear_frame_50,
        R.drawable.newyear_frame_51,
        R.drawable.newyear_frame_52,
        R.drawable.newyear_frame_53,
        R.drawable.newyear_frame_54,
        R.drawable.newyear_frame_55,
        R.drawable.newyear_frame_56,
        R.drawable.newyear_frame_57,
        R.drawable.newyear_frame_58,
        R.drawable.newyear_frame_59
    )

    fun finalFrame(): Int = R.drawable.newyear_frame_59
}
