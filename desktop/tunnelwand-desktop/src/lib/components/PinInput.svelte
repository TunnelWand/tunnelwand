<script lang="ts">
  interface Props {
    value: string;
    length?: number;
    autofocus?: boolean;
    disabled?: boolean;
    testid?: string;
    /** Called once the user has filled every digit. */
    onComplete?: () => void;
  }

  let {
    value = $bindable(''),
    length = 6,
    autofocus = false,
    disabled = false,
    testid = 'pin-input',
    onComplete,
  }: Props = $props();

  let inputs = $state<HTMLInputElement[]>([]);

  function digitAt(i: number): string {
    return value[i] ?? '';
  }

  function setValue(next: string) {
    value = next.replace(/\D/g, '').slice(0, length);
    // Keep the DOM in sync since the inputs are uncontrolled while typing.
    for (let k = 0; k < length; k++) {
      if (inputs[k]) inputs[k].value = value[k] ?? '';
    }
    if (value.length === length) onComplete?.();
  }

  function handleInput(i: number, e: Event) {
    const target = e.target as HTMLInputElement;
    const typed = target.value.replace(/\D/g, '');
    if (!typed) {
      const arr = value.padEnd(length, ' ').split('');
      arr[i] = '';
      setValue(arr.join('').replace(/ /g, ''));
      return;
    }
    if (typed.length > 1) {
      // Pasted / fast-typed multiple digits — fill forward from here.
      const arr = value.split('');
      let j = i;
      for (const ch of typed) {
        if (j >= length) break;
        arr[j++] = ch;
      }
      setValue(arr.join(''));
      inputs[Math.min(j, length - 1)]?.focus();
      return;
    }
    const arr = value.split('');
    arr[i] = typed;
    setValue(arr.join(''));
    if (i < length - 1) inputs[i + 1]?.focus();
  }

  function handleKeydown(i: number, e: KeyboardEvent) {
    if (e.key === 'Backspace') {
      e.preventDefault();
      const arr = value.padEnd(length, ' ').split('');
      if (arr[i] && arr[i] !== ' ') {
        arr[i] = '';
        setValue(arr.join('').replace(/ /g, ''));
      } else if (i > 0) {
        arr[i - 1] = '';
        setValue(arr.join('').replace(/ /g, ''));
        inputs[i - 1]?.focus();
      }
    } else if (e.key === 'ArrowLeft' && i > 0) {
      e.preventDefault();
      inputs[i - 1]?.focus();
    } else if (e.key === 'ArrowRight' && i < length - 1) {
      e.preventDefault();
      inputs[i + 1]?.focus();
    }
  }

  function handlePaste(e: ClipboardEvent) {
    e.preventDefault();
    const text = (e.clipboardData?.getData('text') ?? '').replace(/\D/g, '');
    if (text) {
      setValue(text);
      inputs[Math.min(text.length, length - 1)]?.focus();
    }
  }

  $effect(() => {
    if (autofocus) inputs[0]?.focus();
  });
</script>

<div class="flex items-center justify-center gap-2" onpaste={handlePaste}>
  {#each Array(length) as _, i (i)}
    <input
      bind:this={inputs[i]}
      data-testid={`${testid}-${i}`}
      type="password"
      inputmode="numeric"
      autocomplete="off"
      maxlength="1"
      aria-label={`PIN digit ${i + 1}`}
      {disabled}
      value={digitAt(i)}
      oninput={(e) => handleInput(i, e)}
      onkeydown={(e) => handleKeydown(i, e)}
      onfocus={(e) => (e.currentTarget as HTMLInputElement).select()}
      class="h-14 w-12 rounded-lg border-2 border-transparent bg-bg-raised text-center text-lg font-medium text-text-primary focus:border-accent focus:outline-none disabled:cursor-not-allowed disabled:opacity-50"
    />
  {/each}
</div>
