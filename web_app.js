let sessionId = null;
let selectedIndex = null;
let pendingNextPayload = null;

const setupCard = document.getElementById("setup-card");
const quizCard = document.getElementById("quiz-card");
const summaryCard = document.getElementById("summary-card");
const participantInput = document.getElementById("participant-input");
const topicSelect = document.getElementById("topic-select");
const startBtn = document.getElementById("start-btn");
const progressLabel = document.getElementById("progress-label");
const scoreLabel = document.getElementById("score-label");
const questionPrompt = document.getElementById("question-prompt");
const optionsList = document.getElementById("options-list");
const feedbackBanner = document.getElementById("feedback-banner");
const submitAnswerBtn = document.getElementById("submit-answer-btn");
const nextBtn = document.getElementById("next-btn");
const summaryStats = document.getElementById("summary-stats");
const historyList = document.getElementById("history-list");
const restartBtn = document.getElementById("restart-btn");

async function loadTopics() {
  try {
    const res = await fetch("/api/quizzes");
    if (!res.ok) return;
    const data = await res.json();
    if (Array.isArray(data.topics) && data.topics.length > 0) {
      topicSelect.innerHTML = data.topics
        .map(t => `<option value="${t.name}">${t.name} (${t.questionCount} Qs)</option>`)
        .join("");
    }
  } catch (_) {}
}

startBtn.addEventListener("click", async () => {
  const participant = participantInput.value.trim() || "Student";
  const topic = topicSelect.value;
  const res = await fetch("/api/session/start", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ participant, topic })
  });
  const data = await res.json();
  sessionId = data.sessionId;
  setupCard.classList.add("hidden");
  summaryCard.classList.add("hidden");
  quizCard.classList.remove("hidden");
  renderQuestion(data);
});

function renderQuestion(data) {
  selectedIndex = null;
  pendingNextPayload = null;
  submitAnswerBtn.disabled = true;
  submitAnswerBtn.classList.remove("hidden");
  nextBtn.classList.add("hidden");
  feedbackBanner.classList.add("hidden");

  progressLabel.textContent = `Question ${data.questionNumber} of ${data.totalQuestions}`;
  scoreLabel.textContent = `Score: ${data.score}`;
  questionPrompt.textContent = data.question.prompt;
  optionsList.innerHTML = "";

  data.question.options.forEach((opt, idx) => {
    const btn = document.createElement("button");
    btn.type = "button";
    btn.className = "option-btn";
    btn.textContent = `${String.fromCharCode(65 + idx)}. ${opt}`;
    btn.addEventListener("click", () => {
      document.querySelectorAll(".option-btn").forEach(el => el.classList.remove("selected"));
      btn.classList.add("selected");
      selectedIndex = idx;
      submitAnswerBtn.disabled = false;
    });
    optionsList.appendChild(btn);
  });
}

submitAnswerBtn.addEventListener("click", async () => {
  if (selectedIndex === null || !sessionId) return;
  const res = await fetch("/api/session/answer", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ sessionId, selectedIndex })
  });
  const data = await res.json();
  pendingNextPayload = data;
  scoreLabel.textContent = `Score: ${data.score}`;
  submitAnswerBtn.classList.add("hidden");
  nextBtn.classList.remove("hidden");
  nextBtn.textContent = data.completed ? "View Summary" : "Next Question";

  if (data.feedback) {
    feedbackBanner.classList.remove("hidden", "ok", "err");
    if (data.feedback.correct) {
      feedbackBanner.classList.add("ok");
      feedbackBanner.textContent = "Correct!";
    } else {
      feedbackBanner.classList.add("err");
      feedbackBanner.textContent = `Incorrect. Correct answer: ${data.feedback.correctOption}`;
    }
  }
});

nextBtn.addEventListener("click", () => {
  if (!pendingNextPayload) return;
  if (pendingNextPayload.completed) {
    renderSummary(pendingNextPayload);
  } else {
    renderQuestion(pendingNextPayload);
  }
});

function renderSummary(data) {
  quizCard.classList.add("hidden");
  summaryCard.classList.remove("hidden");
  summaryStats.textContent = `${data.participant} (${data.topic}): ${data.score}/${data.totalQuestions} (${data.percentage}%)`;
  historyList.innerHTML = "";
  (data.history || []).forEach(item => {
    const li = document.createElement("li");
    li.className = `history-item ${item.correct ? "pass" : "fail"}`;
    li.textContent = `[${item.questionId}] ${item.prompt} — ${item.correct ? "Correct" : "Incorrect"}`;
    historyList.appendChild(li);
  });
}

restartBtn.addEventListener("click", () => {
  summaryCard.classList.add("hidden");
  setupCard.classList.remove("hidden");
});

loadTopics();
