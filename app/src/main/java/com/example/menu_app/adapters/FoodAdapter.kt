package com.example.menu_app.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.example.menu_app.R
import com.example.menu_app.data.CartManager
import com.example.menu_app.data.MenuItem
import com.example.menu_app.utils.Money
import com.example.menu_app.utils.loadMenuImage

class FoodAdapter(
    private var foodList: List<MenuItem>,
    private val onItemClick: (MenuItem) -> Unit,
    private val onCartUpdated: () -> Unit // Notifies host fragment to update main badges & views
) : RecyclerView.Adapter<FoodAdapter.FoodViewHolder>() {

    class FoodViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val foodImage: ImageView = itemView.findViewById(R.id.imageViewFood)
        val foodName: TextView = itemView.findViewById(R.id.textViewFoodName)
        val foodDesc: TextView = itemView.findViewById(R.id.textViewFoodDesc)
        val foodUnavailable: TextView = itemView.findViewById(R.id.textViewUnavailable)
        val foodPrice: TextView = itemView.findViewById(R.id.textViewFoodPrice)
        val btnAddToCart: Button = itemView.findViewById(R.id.btnAddToCart)

        // Counter components layout targets
        val layoutCounter: LinearLayout = itemView.findViewById(R.id.layoutQuantityCounter)
        val btnMinus: Button = itemView.findViewById(R.id.btnMinus)
        val btnPlus: Button = itemView.findViewById(R.id.btnPlus)
        val tvQuantity: TextView = itemView.findViewById(R.id.textViewQuantity)
    }

    fun updateList(newList: List<MenuItem>) {
        val diffCallback = FoodDiffCallback(this.foodList, newList)
        val diffResult = DiffUtil.calculateDiff(diffCallback)
        this.foodList = newList
        diffResult.dispatchUpdatesTo(this)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FoodViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_food, parent, false)
        return FoodViewHolder(view)
    }

    override fun onBindViewHolder(holder: FoodViewHolder, position: Int) {
        val currentItem = foodList[position]
        holder.foodImage.loadMenuImage(currentItem.id, currentItem.imageUrl)
        holder.foodName.text = currentItem.name
        holder.foodDesc.text = currentItem.description
        holder.foodDesc.isVisible = currentItem.description.isNotBlank()
        holder.foodUnavailable.isVisible = !currentItem.available
        holder.foodImage.alpha = if (currentItem.available) 1f else 0.5f
        holder.foodPrice.text = Money.formatRupees(currentItem.price)

        // Read the current shared cart quantity for this menu item.
        val currentQty = CartManager.quantityOf(currentItem.id)

        holder.btnAddToCart.contentDescription =
            holder.itemView.context.getString(R.string.menu_add_item, currentItem.name)
        holder.btnPlus.isEnabled = currentItem.available && currentQty < currentItem.maxQuantity

        if (currentQty > 0) {
            holder.btnAddToCart.visibility = View.GONE
            holder.layoutCounter.visibility = View.VISIBLE
            holder.tvQuantity.text = currentQty.toString()
        } else {
            holder.btnAddToCart.isVisible = currentItem.available
            holder.layoutCounter.visibility = View.GONE
        }

        holder.itemView.setOnClickListener { onItemClick(currentItem) }

        // Click actions forwarding data up through the update tracking pipe loops
        holder.btnAddToCart.setOnClickListener {
            CartManager.add(currentItem, 1, "")
            cartChanged(holder)
        }

        holder.btnPlus.setOnClickListener {
            CartManager.add(currentItem, 1, "")
            cartChanged(holder)
        }

        holder.btnMinus.setOnClickListener {
            CartManager.removeOne(currentItem.id)
            cartChanged(holder)
        }
    }

    /** Live menu updates can move rows, so the position is looked up at click time. */
    private fun cartChanged(holder: FoodViewHolder) {
        val position = holder.adapterPosition
        if (position != RecyclerView.NO_POSITION) notifyItemChanged(position)
        onCartUpdated()
    }

    override fun getItemCount(): Int = foodList.size
}

class FoodDiffCallback(private val oldList: List<MenuItem>, private val newList: List<MenuItem>) : DiffUtil.Callback() {
    override fun getOldListSize(): Int = oldList.size
    override fun getNewListSize(): Int = newList.size
    override fun areItemsTheSame(oldItemPos: Int, newItemPos: Int): Boolean =
        oldList[oldItemPos].id == newList[newItemPos].id
    override fun areContentsTheSame(oldItemPos: Int, newItemPos: Int): Boolean = oldList[oldItemPos] == newList[newItemPos]

}
