package world.bentobox.boxed.objects;

import com.google.gson.annotations.Expose;

import world.bentobox.bentobox.database.objects.DataObject;
import world.bentobox.bentobox.database.objects.Table;

/**
 * What the land of an area holds, kept so that it only has to be looked at once. The
 * unique id is the area's name.
 * @author tastybento
 */
@Table(name = "BoxedLand")
public class LandRecord implements DataObject {

    @Expose
    String uniqueId;
    @Expose
    String stamp = "";
    @Expose
    String land = "";

    /**
     * @param uniqueId the area's name
     */
    public LandRecord(String uniqueId) {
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
     * @return what the land was when it was looked at. The record is only good for that land.
     */
    public String getStamp() {
        return stamp;
    }

    /**
     * @param stamp what the land was when it was looked at
     */
    public void setStamp(String stamp) {
        this.stamp = stamp;
    }

    /**
     * @return the survey of the land, packed and written as text
     */
    public String getLand() {
        return land;
    }

    /**
     * @param land the survey of the land, packed and written as text
     */
    public void setLand(String land) {
        this.land = land;
    }
}
