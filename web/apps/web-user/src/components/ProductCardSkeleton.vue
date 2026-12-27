<template>
  <div class="p-skeleton" aria-hidden="true">
    <div class="sk-thumb shimmer"></div>
    <div class="sk-body">
      <div class="sk-line shimmer w40"></div>
      <div class="sk-line shimmer"></div>
      <div class="sk-line shimmer w70"></div>
      <div class="sk-line shimmer w50 tall"></div>
    </div>
  </div>
</template>

<style scoped>
.p-skeleton {
  overflow: hidden;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
}

.sk-thumb {
  aspect-ratio: 1 / 1;
}

.sk-body {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px;
}

.sk-line {
  height: 12px;
  border-radius: 3px;
}

.sk-line.tall {
  height: 20px;
}

.w40 {
  width: 40%;
}

.w70 {
  width: 70%;
}

.w50 {
  width: 50%;
}

.shimmer {
  background: linear-gradient(90deg, var(--skeleton) 25%, var(--skeleton-light) 37%, var(--skeleton) 63%);
  background-size: 400% 100%;
  animation: shimmer 1.4s ease infinite;
}

@keyframes shimmer {
  0% {
    background-position: 100% 50%;
  }
  100% {
    background-position: 0 50%;
  }
}

@media (max-width: 767px) {
  .sk-body {
    gap: 6px;
    padding: 8px;
  }

  .sk-line {
    height: 10px;
  }

  .sk-line.tall {
    height: 16px;
  }
}
</style>
