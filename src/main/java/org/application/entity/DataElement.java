package org.application.entity;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class DataElement {
    //object fields
    private final String id;
    private final String name;
    private String value;
    private final List<DataElement> childElements = new ArrayList<>();

    //constructor for private fields
    public DataElement(String id, String name, String value){
        this.id = Objects.requireNonNull(id, "id cannot be null");
        this.name = Objects.requireNonNull(name, "name cannot be null");
        this.value = Objects.requireNonNull(value, "value cannot be null");
    }

    //basic object methods
    public String getId(){
        return id;
    }

    public String getName(){
        return name;
    }

    public String getValue(){
        return value;
    }

    public List<DataElement> getChildElements(){
        return childElements;
    }

    public void setValue(String targetValue){
        this.value = targetValue;
    }

    public void addChildElement(DataElement targetChildElement){
        childElements.add(Objects.requireNonNull(targetChildElement, "Child Element cannot be null"));
    }

    public void deleteChildElement(DataElement targetChildElement){
        childElements.remove(targetChildElement);
    }

    public void deleteChildElementByName(String targetChildElementName){
        int removeCount = 0;
        for(DataElement child : childElements){
            if(child.name.equalsIgnoreCase(targetChildElementName)){
                childElements.remove(child);
                removeCount ++;
            }
        }
        if(removeCount == 0){
            System.out.println("child element does not exist");
        }
    }

    //advanced object methods
    public DataElement findElementById(String targetId){
        if(this.id.equals(targetId)){
            return this;
        }
        for(DataElement child : childElements){
            if(child.id.equals(targetId)){
                return child;
            }
        }
        return null;
    }

    public DataElement gets(String targetName){
        if(this.name.equalsIgnoreCase(targetName)){
            return this;
        }
        for (DataElement child : childElements){
            if(child.name.equalsIgnoreCase(targetName)){
                return child;
            }
        }
        return null;
    }

}
