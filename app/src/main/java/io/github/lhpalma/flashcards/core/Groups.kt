// Lógica pura dos grupos de decks (árvore). Sem acesso a banco, fácil de testar.
package io.github.lhpalma.flashcards.core

import io.github.lhpalma.flashcards.data.Deck
import io.github.lhpalma.flashcards.data.Group
import java.text.Collator
import java.util.Locale

class GroupNode(val group: Group) {
    val children = mutableListOf<GroupNode>()
    val decks = mutableListOf<Deck>()
}

data class Tree(val roots: List<GroupNode>, val looseDecks: List<Deck>) // looseDecks: decks fora de qualquer grupo

private val collator: Collator = Collator.getInstance(Locale.forLanguageTag("pt-BR")).apply { strength = Collator.PRIMARY }
private val chunk = Regex("\\d+|\\D+")

/** Ordem "natural" e sem diferenciar maiúsculas nem acentos: "Cap 2" vem antes de "Cap 10". */
fun naturalCompare(a: String, b: String): Int {
    val pa = chunk.findAll(a).map { it.value }.toList()
    val pb = chunk.findAll(b).map { it.value }.toList()
    for (i in 0 until minOf(pa.size, pb.size)) {
        val x = pa[i]
        val y = pb[i]
        val c = if (x[0].isDigit() && y[0].isDigit()) {
            x.toBigInteger().compareTo(y.toBigInteger())
        } else {
            collator.compare(x, y)
        }
        if (c != 0) return c
    }
    return pa.size.compareTo(pb.size)
}

private val byGroupName = Comparator<GroupNode> { a, b -> naturalCompare(a.group.name, b.group.name) }
private val byDeckName = Comparator<Deck> { a, b -> naturalCompare(a.name, b.name) }

/**
 * Monta a árvore. É tolerante a dados ruins (por exemplo, de um backup antigo ou editado à mão):
 * grupo com pai inexistente ou em ciclo vira raiz, e deck com grupo inexistente fica solto.
 */
fun buildTree(groups: List<Group>, decks: List<Deck>): Tree {
    val byId = groups.associateBy { it.id }
    val nodes = groups.associate { it.id to GroupNode(it) }

    fun inCycle(g: Group): Boolean {
        val seen = HashSet<Long>()
        var cur: Group? = g
        while (cur != null) {
            if (!seen.add(cur.id)) return true
            cur = cur.parentId?.let { byId[it] }
        }
        return false
    }

    val roots = mutableListOf<GroupNode>()
    for (g in groups) {
        val node = nodes.getValue(g.id)
        val parent = if (g.parentId != null && !inCycle(g)) nodes[g.parentId] else null
        (parent?.children ?: roots).add(node)
    }

    val loose = mutableListOf<Deck>()
    for (d in decks) {
        val node = d.groupId?.let { nodes[it] }
        (node?.decks ?: loose).add(d)
    }

    fun sort(list: MutableList<GroupNode>) {
        list.sortWith(byGroupName)
        for (n in list) {
            n.decks.sortWith(byDeckName)
            sort(n.children)
        }
    }
    sort(roots)
    loose.sortWith(byDeckName)
    return Tree(roots, loose)
}

fun subtreeDeckIds(node: GroupNode): List<Long> = node.decks.map { it.id } + node.children.flatMap { subtreeDeckIds(it) }

fun findNode(roots: List<GroupNode>, id: Long): GroupNode? {
    for (r in roots) {
        if (r.group.id == id) return r
        findNode(r.children, id)?.let { return it }
    }
    return null
}

/** Nomes do grupo, da raiz até ele. Vazio se [id] for nulo ou não existir. */
fun groupPath(groups: List<Group>, id: Long?): List<String> {
    val byId = groups.associateBy { it.id }
    val out = ArrayDeque<String>()
    val seen = HashSet<Long>()
    var cur = id?.let { byId[it] }
    while (cur != null && seen.add(cur.id)) {
        out.addFirst(cur.name)
        cur = cur.parentId?.let { byId[it] }
    }
    return out.toList()
}

/** O grupo e todos os que estão abaixo dele. */
fun descendantIds(groups: List<Group>, id: Long): Set<Long> {
    val out = linkedSetOf(id)
    var grew = true
    while (grew) {
        grew = false
        for (g in groups) {
            if (g.parentId != null && g.parentId in out && g.id !in out) {
                out.add(g.id)
                grew = true
            }
        }
    }
    return out
}

data class GroupOption(val id: Long, val label: String, val depth: Int) // label: caminho completo, ex.: "Livros / Psicologia"

/** Lista plana em ordem de árvore, para seletores. [exclude] tira esses grupos e tudo abaixo deles. */
fun groupOptions(groups: List<Group>, exclude: Set<Long> = emptySet()): List<GroupOption> {
    val out = mutableListOf<GroupOption>()
    fun walk(nodes: List<GroupNode>, depth: Int, trail: List<String>) {
        for (n in nodes) {
            if (n.group.id in exclude) continue
            val path = trail + n.group.name
            out.add(GroupOption(n.group.id, path.joinToString(" / "), depth))
            walk(n.children, depth + 1, path)
        }
    }
    walk(buildTree(groups, emptyList()).roots, 0, emptyList())
    return out
}
