"use strict";

// All of the screenshots and widget examples remain readable without JavaScript.
const picker = document.getElementById("widget-picker");
const buttons = Array.from(picker.querySelectorAll("button"));

function showPair(selected) {
  for (const button of buttons) {
    const active = selected === button;
    const panel = document.getElementById(button.getAttribute("aria-controls"));
    panel.hidden = !active;
    panel.classList.toggle("arrive", active);
    button.setAttribute("aria-pressed", String(active));
  }
}

for (const button of buttons) {
  button.addEventListener("click", () => showPair(button));
}
showPair(buttons[0]);
picker.hidden = false;

// This is the same short, local recording that plays in the Android app.
const recording = document.getElementById("recording");
const player = document.getElementById("player");
const statusLine = document.getElementById("voice-status");

function updatePlayer(message, active) {
  player.toggleAttribute("data-playing", active);
  player.setAttribute("aria-label", message);
  statusLine.textContent = message;
}

function showError() {
  player.hidden = true;
  statusLine.textContent = "Audio unavailable. Read the introduction below.";
  document.querySelector(".sample details").open = true;
}

recording.addEventListener("playing", () => updatePlayer("Pause Aura’s introduction", true));
recording.addEventListener("pause", () => updatePlayer("Resume Aura’s introduction", false));
recording.addEventListener("ended", () => updatePlayer("Replay Aura’s introduction", false));
recording.addEventListener("error", showError);
player.addEventListener("click", async () => {
  if (!recording.paused) {
    recording.pause();
    return;
  }
  try {
    updatePlayer("Starting Aura’s introduction…", true);
    await recording.play();
  } catch (error) {
    if (error.name !== "AbortError") showError();
  }
});
recording.hidden = true;
player.hidden = false;
