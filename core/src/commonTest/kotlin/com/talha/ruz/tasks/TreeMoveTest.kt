package com.talha.ruz.tasks

import kotlin.test.Test
import kotlin.test.assertEquals

class TreeMoveTest {
    // YAP (a1, a2), OKU (b1), IZLE
    private val rows = listOf(
        TreeRow("YAP", null, true),
        TreeRow("a1", "YAP", false),
        TreeRow("a2", "YAP", false),
        TreeRow("OKU", null, true),
        TreeRow("b1", "OKU", false),
        TreeRow("IZLE", null, false),
    )

    @Test fun moveTopLevelDown() {
        // IZLE en üste
        assertEquals(TreeMove(null, 0), planTreeMove(rows, "IZLE", 0, 0))
    }

    @Test fun parentCarriesChildren() {
        // YAP bloğu çıkınca kalan: OKU, b1, IZLE. IZLE'nin altına bırak → 2 üst seviyeden sonra.
        assertEquals(TreeMove(null, 2), planTreeMove(rows, "YAP", 3, 0))
    }

    @Test fun childStaysChildWhenMovedAmongSiblings() {
        // a2'yi a1'in üstüne: kalan YAP, a1, OKU... index 1
        assertEquals(TreeMove("YAP", 0), planTreeMove(rows, "a2", 1, 0))
    }

    @Test fun childMovesToAnotherParent() {
        // a1'i b1'in altına: kalan YAP, a2, OKU, b1, IZLE → index 4
        assertEquals(TreeMove("OKU", 1), planTreeMove(rows, "a1", 4, 0))
    }

    @Test fun indentMakesSubtask() {
        // IZLE'yi sağa çek, yerinde kalsın: kalan YAP, a1, a2, OKU, b1 → index 5, üstü OKU
        assertEquals(TreeMove("OKU", 1), planTreeMove(rows, "IZLE", 5, +1))
    }

    @Test fun outdentMakesTopLevel() {
        // b1'i sola çek, yerinde: kalan YAP, a1, a2, OKU, IZLE → index 4 → OKU'dan sonra (2 üst seviye önce)
        assertEquals(TreeMove(null, 2), planTreeMove(rows, "b1", 4, -1))
    }

    @Test fun topLevelDroppedBetweenChildrenBecomesChild() {
        // IZLE'yi a1 ile a2 arasına
        assertEquals(TreeMove("YAP", 1), planTreeMove(rows, "IZLE", 2, 0))
    }

    @Test fun parentWithChildrenCannotBeIndented() {
        assertEquals(TreeMove(null, 1), planTreeMove(rows, "OKU", 3, +1))
    }

    @Test fun indentUnderCollapsedParentAppends() {
        val collapsed = listOf(TreeRow("YAP", null, true), TreeRow("X", null, false))
        assertEquals(TreeMove("YAP", -1), planTreeMove(collapsed, "X", 1, +1))
    }
}
