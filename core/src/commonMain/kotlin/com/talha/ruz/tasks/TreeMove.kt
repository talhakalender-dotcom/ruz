package com.talha.ruz.tasks

/** Listede görünen bir satır: üst görev (parentId = null) ya da alt görev. */
data class TreeRow(val id: String, val parentId: String?, val hasChildren: Boolean)

/**
 * Sürükleme sonucu: görevin yeni üstü (null = üst seviye) ve kardeşleri arasındaki sırası.
 * [siblingIndex] = -1 ise kardeşlerin sonuna eklenir.
 */
data class TreeMove(val parentId: String?, val siblingIndex: Int)

/**
 * Basılı tutup sürüklenen görevin yeni yerini bulur (Google Görevler gibi tek kademe alt görev).
 *
 * [rows]: ekranda görünen satırlar, görünüş sırasıyla (alt görevler üstünün hemen altında).
 * Üst görev sürüklenince görünen alt görevleri de onunla gider.
 * [dropIndex]: sürüklenen blok çıkarıldıktan sonra kalan satırlar arasında bırakılan yer (0..size).
 * [indent]: +1 sağa çekildi (alt görev yap), -1 sola çekildi (üst seviyeye çıkar), 0 yalnız dikey.
 */
fun planTreeMove(rows: List<TreeRow>, draggedId: String, dropIndex: Int, indent: Int): TreeMove {
    val dragged = rows.first { it.id == draggedId }
    val rest = rows.filter { it.id != draggedId && !(dragged.parentId == null && it.parentId == draggedId) }
    val i = dropIndex.coerceIn(0, rest.size)
    val above = rest.getOrNull(i - 1)
    val below = rest.getOrNull(i)
    val insideChildren = below?.parentId != null
    val canBeChild = above != null && !dragged.hasChildren
    val wantChild = when {
        !canBeChild -> false
        indent > 0 -> true
        indent < 0 -> false
        dragged.parentId != null -> true
        else -> insideChildren
    }
    val before = rest.subList(0, i)
    if (wantChild) {
        val parent = above!!.parentId ?: above.id
        val visibleSiblings = before.count { it.parentId == parent }
        // Kapalı (alt görevleri gizli) bir üst görevin altına girerse sona eklenir.
        val hiddenChildren = above.id == parent && above.hasChildren && rest.none { it.parentId == parent }
        return TreeMove(parent, if (hiddenChildren) -1 else visibleSiblings)
    }
    // Üst seviye: önündeki üst seviye satırların sayısı kadar (alt görevlerin arasına bırakılırsa üstünün bloğundan sonra).
    return TreeMove(null, before.count { it.parentId == null })
}
