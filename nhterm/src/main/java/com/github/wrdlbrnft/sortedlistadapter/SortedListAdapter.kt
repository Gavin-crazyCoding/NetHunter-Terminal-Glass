package com.github.wrdlbrnft.sortedlistadapter

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView

/**
 * `com.github.wrdlbrnft:sorted-list-adapter` 的最小等价实现（本地 shim）。
 *
 * 为什么需要它：nhterm 上游把颜色编辑器和包管理器两个界面建在这个库上，而该库
 * 只发布在 jitpack 的 `com.github.wrdlbrnft` 坐标下。2026-12 实测该坐标已返回
 * HTTP 401（"Repo not found or no token provided"），jcenter 也已下线，中央仓库
 * 从来没有过这个 artifact —— 也就是说上游仓库按原样 clone 下来是**不可构建**的。
 *
 * 这里按调用点实际用到的 API 面重写一份：
 *   SortedListAdapter<T> / ViewHolder<M> / ViewModel / ComparatorBuilder<T> / Callback / edit()
 * 行为对齐原库：编辑走 diff 提交、列表始终按 comparator 排序、绑定回调 performBind。
 * 类名与包名保持不变，所以 ui/pm 与 ui/customize 下的业务代码一行都不用改。
 */
abstract class SortedListAdapter<M : SortedListAdapter.ViewModel>(
  @Suppress("UNUSED_PARAMETER") context: Context,
  @Suppress("UNUSED_PARAMETER") modelClass: Class<M>,
  private val comparator: Comparator<M>,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

  interface ViewModel {
    fun <T : Any> isSameModelAs(t: T): Boolean
    fun <T : Any> isContentTheSameAs(t: T): Boolean
  }

  interface Callback {
    fun onEditStarted()
    fun onEditFinished()
  }

  abstract class ViewHolder<M : ViewModel>(rootView: View) : RecyclerView.ViewHolder(rootView) {
    @Suppress("UNCHECKED_CAST")
    internal fun bindModel(model: ViewModel) = performBind(model as M)

    abstract fun performBind(item: M)
  }

  class ComparatorBuilder<T> {
    private val comparators = HashMap<Class<*>, Comparator<*>>()

    fun <M : T> setOrderForModel(modelClass: Class<M>, order: Comparator<M>): ComparatorBuilder<T> {
      comparators[modelClass] = order
      return this
    }

    @Suppress("UNCHECKED_CAST")
    fun build(): Comparator<T> = Comparator { a, b ->
      if (a == null || b == null) return@Comparator 0
      val order = comparators[a::class.java]
        ?: comparators.entries.firstOrNull { it.key.isInstance(a) }?.value
      if (order != null) {
        (order as Comparator<Any>).compare(a, b)
      } else {
        a.toString().compareTo(b.toString())
      }
    }
  }

  inner class Editor {
    private var pending: List<M>? = null

    fun add(models: Collection<M>): Editor {
      pending = current + models
      return this
    }

    fun replaceAll(models: List<M>): Editor {
      pending = models
      return this
    }

    fun commit(): Boolean {
      val next = pending ?: return false
      pending = null
      submit(next)
      return true
    }
  }

  private var current: List<M> = emptyList()
  private val callbacks = ArrayList<Callback>()

  fun addCallback(callback: Callback) {
    callbacks.add(callback)
  }

  fun removeCallback(callback: Callback) {
    callbacks.remove(callback)
  }

  fun edit(): Editor = Editor()

  fun getItem(position: Int): M = current[position]

  override fun getItemCount(): Int = current.size

  private fun submit(nextUnsorted: List<M>) {
    callbacks.forEach { it.onEditStarted() }
    val next = nextUnsorted.sortedWith(comparator)
    val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
      override fun getOldListSize() = current.size
      override fun getNewListSize() = next.size

      override fun areItemsTheSame(oldPos: Int, newPos: Int) =
        current[oldPos].isSameModelAs(next[newPos])

      override fun areContentsTheSame(oldPos: Int, newPos: Int) =
        current[oldPos].isContentTheSameAs(next[newPos])
    })
    current = next
    diff.dispatchUpdatesTo(this)
    callbacks.forEach { it.onEditFinished() }
  }

  final override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
    return onCreateViewHolder(LayoutInflater.from(parent.context), parent, viewType)
  }

  abstract fun onCreateViewHolder(
    inflater: LayoutInflater,
    parent: ViewGroup,
    viewType: Int,
  ): ViewHolder<out M>

  final override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
    @Suppress("UNCHECKED_CAST")
    (holder as ViewHolder<M>).bindModel(current[position])
  }
}
