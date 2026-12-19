package com.circleup.media.dto;

import com.circleup.media.entity.AlbumVisibility;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonSetter;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Partial update request payload for an existing album.
 * Tracks which fields were explicitly supplied so omitted fields are preserved
 * while an explicit null description clears the description.
 */
public class UpdateAlbumRequest {

	private String title;
	private boolean titleProvided;

	private String description;
	private boolean descriptionProvided;

	private AlbumVisibility visibility;
	private boolean visibilityProvided;

	private final Set<String> unknownFields = new LinkedHashSet<>();

	@JsonSetter("title")
	public void setTitle(String title) {
		this.title = title;
		this.titleProvided = true;
	}

	@JsonSetter("description")
	public void setDescription(String description) {
		this.description = description;
		this.descriptionProvided = true;
	}

	@JsonSetter("visibility")
	public void setVisibility(AlbumVisibility visibility) {
		this.visibility = visibility;
		this.visibilityProvided = true;
	}

	@JsonAnySetter
	public void handleUnknownField(String name, Object value) {
		this.unknownFields.add(name);
	}

	public String getTitle() {
		return title;
	}

	public boolean isTitleProvided() {
		return titleProvided;
	}

	public String getDescription() {
		return description;
	}

	public boolean isDescriptionProvided() {
		return descriptionProvided;
	}

	public AlbumVisibility getVisibility() {
		return visibility;
	}

	public boolean isVisibilityProvided() {
		return visibilityProvided;
	}

	public Set<String> getUnknownFields() {
		return Collections.unmodifiableSet(unknownFields);
	}

	public boolean hasAnySupportedField() {
		return titleProvided || descriptionProvided || visibilityProvided;
	}
}
