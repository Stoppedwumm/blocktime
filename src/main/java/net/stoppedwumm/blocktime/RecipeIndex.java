package net.stoppedwumm.blocktime;

import java.util.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.recipe.display.*;

final class RecipeIndex {
    static List<Recipes.Card> read(MinecraftClient mc) {
        var context=SlotDisplayContexts.createParameters(mc.world);
        List<Recipes.Card> cards=new ArrayList<>();
        for (var group:mc.player.getRecipeBook().getOrderedResults()) {
            for (var entry:group.getAllRecipes()) {
                try {
                    var display=entry.display();
                    var result=display.result().getFirst(context);
                    if (result.isEmpty()) continue;
                    String name=result.getName().getString()+(result.getCount()>1 ? " x"+result.getCount() : "");
                    String station=display.craftingStation().getFirst(context).getName().getString();
                    int width;
                    List<SlotDisplay> slots;
                    switch (display) {
                        case ShapedCraftingRecipeDisplay s -> { slots=s.ingredients(); width=s.width(); }
                        case ShapelessCraftingRecipeDisplay s -> { slots=s.ingredients(); width=3; station="Shapeless crafting"; }
                        case FurnaceRecipeDisplay f -> { slots=List.of(f.ingredient(),f.fuel()); width=1; }
                        case StonecutterRecipeDisplay s -> { slots=List.of(s.input()); width=1; }
                        case SmithingRecipeDisplay s -> { slots=List.of(s.template(),s.base(),s.addition()); width=3; }
                        default -> { continue; }
                    }
                    if (slots.isEmpty() || slots.size()>9 || width<1 || width>3) continue;
                    var ingredients=slots.stream().map(slot -> slot.getStacks(context).stream()
                        .filter(stack -> !stack.isEmpty()).map(stack -> stack.getName().getString())
                        .distinct().toList()).toList();
                    cards.add(new Recipes.Card(name,station,width,ingredients));
                } catch (RuntimeException unsupported) {
                    // A custom display may need context unavailable to the client.
                }
            }
        }
        cards.sort(Comparator.comparing(Recipes.Card::result,String.CASE_INSENSITIVE_ORDER));
        return cards;
    }
}
