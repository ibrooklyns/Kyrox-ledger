package com.kyrox.ledger

/**
 * Official Kyrox brand constants: the "Handoff" Prism mark (two hexagon halves sliding past each other)
 * on the "Handoff" background, a blue gradient 3D7BFF at the top left to 0A1250 at the bottom right. The mark is white,
 * and its right half is a solid light blue tint (BBD1FF; 3D7BFF on light backgrounds) so it never turns grey on dark screens.
 * The logo files in res/drawable-nodpi (prism_mark_*, prism_app_icon) are the approved artwork: never recolour,
 * re-gradient or restyle them.
 */

/** Width / height of the tightly-cropped Prism mark images (prism_mark_color, prism_mark_color_light). */
const val PRISM_MARK_RATIO = 330f / 430f

/** Brand red #FF0000 as an Android colour int, used to tint notifications. */
val PRISM_ACCENT: Int = android.graphics.Color.rgb(255, 0, 0)
