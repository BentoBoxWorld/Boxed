package world.bentobox.boxed.objects;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.annotations.Expose;

import world.bentobox.bentobox.database.objects.DataObject;
import world.bentobox.bentobox.database.objects.Table;

/**
 * Stores the advancements for the island
 * @author tastybento
 *
 */
@Table(name = "IslandAdvancements")
public class IslandAdvancements implements DataObject {

    @Expose
    String uniqueId;
    @Expose
    List<String> advancements = new ArrayList<>();
    @Expose
    int deeds;

    /**
     * @param uniqueId unique ID
     */
    public IslandAdvancements(String uniqueId) {
        this.uniqueId = uniqueId;
    }

    @Override
    public String getUniqueId() {
        return uniqueId;
    }

    @Override
    public void setUniqueId(String uniqueId) {
        this.uniqueId = uniqueId;
    }

    /**
     * @return the advancements
     */
    public List<String> getAdvancements() {
        return advancements;
    }

    /**
     * @return how many land deeds the box has used. Each made it larger by one.
     */
    public int getDeeds() {
        return deeds;
    }

    /**
     * @param deeds how many land deeds the box has used
     */
    public void setDeeds(int deeds) {
        this.deeds = deeds;
    }

    /**
     * @param advancements the advancements to set
     */
    public void setAdvancements(List<String> advancements) {
        this.advancements = advancements;
    }

}
